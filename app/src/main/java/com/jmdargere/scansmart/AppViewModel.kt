package com.jmdargere.scansmart

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jmdargere.scansmart.data.Coins
import com.jmdargere.scansmart.data.DocEnregistre
import com.jmdargere.scansmart.data.Document
import com.jmdargere.scansmart.data.Export
import com.jmdargere.scansmart.data.Images
import com.jmdargere.scansmart.data.MiseAJour
import com.jmdargere.scansmart.data.Page
import com.jmdargere.scansmart.data.Reglages
import com.jmdargere.scansmart.data.Resultat
import com.jmdargere.scansmart.data.Texte
import com.jmdargere.scansmart.data.Carte
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Travail en cours : titre, etape, pourcentage (pour le sablier, comme Clean Smart). */
data class Busy(val title: String, val step: String = "", val pct: Int = 0, val start: Long = System.currentTimeMillis())

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context get() = getApplication()
    private val doc = Document(app)
    /** Etat du document en cours garde entre deux ouvertures : deja enregistre ? et son nom. */
    private val etat = app.getSharedPreferences("document", Context.MODE_PRIVATE)

    var reglages by mutableStateOf(Reglages.load(app)); private set
    var busy by mutableStateOf<Busy?>(null); private set
    var message by mutableStateOf<String?>(null)
    /** Bandeau vert « TERMINÉ » affiche a la fin d'un travail long. */
    var done by mutableStateOf<String?>(null)

    /** Les pages du document en cours, dans l'ordre. */
    var pages by mutableStateOf(doc.charger()); private set
    /** Les pages ont-elles change depuis le dernier enregistrement ? */
    private var modifieEtat by mutableStateOf(pages.isNotEmpty() && etat.getBoolean("modifie", true))
    var modifie: Boolean
        get() = modifieEtat
        private set(v) { modifieEtat = v; etat.edit().putBoolean("modifie", v).apply() }
    /** Derniere page retiree (pour « Remettre ») et sa place. */
    var retiree by mutableStateOf<Pair<Page, Int>?>(null); private set
    /** Nom du document (propose avec la date : « Scan du 29-11-2026 à 14h05 »). */
    private var nomEtat by mutableStateOf(etat.getString("nom", null)?.takeIf { pages.isNotEmpty() } ?: nomDuJour())
    var nom: String
        get() = nomEtat
        set(v) { nomEtat = v; etat.edit().putString("nom", v).apply() }
    /** Ce qui vient d'etre enregistre (fenetre « Envoyer par mail / Partager / Ouvrir »). */
    var resultat by mutableStateOf<Resultat?>(null)
    var documents by mutableStateOf<List<DocEnregistre>>(emptyList()); private set

    /** Nom de la nouvelle version disponible sur GitHub (null = a jour). */
    var nouvelleVersion by mutableStateOf<String?>(null); private set

    init {
        // le nom propose est garde : il ne change pas si l'appli est fermee puis rouverte
        nom = nomEtat
        verifierMiseAJour(false)
        rafraichirDocuments()
    }

    fun fichierPage(p: Page) = doc.page(p)
    fun fichierOrigine(p: Page) = doc.origine(p)
    fun coins(p: Page) = doc.coins(p)

    private fun nomDuJour(): String =
        "Scan du " + SimpleDateFormat("dd-MM-yyyy 'à' HH'h'mm", Locale.FRANCE).format(Date())

    private fun say(t: String) { message = t }

    private fun progress(): (String, Int) -> Unit {
        // au plus une mise a jour de l'ecran tous les 150 ms
        var dernier = 0L
        return { step, pct ->
            val t = System.currentTimeMillis()
            if (t - dernier >= 150 || pct >= 100) {
                dernier = t
                viewModelScope.launch(Dispatchers.Main) { busy?.let { busy = it.copy(step = step, pct = pct.coerceIn(0, 100)) } }
            }
        }
    }

    private fun run(title: String, bandeau: Boolean = true, apres: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy != null) return
        busy = Busy(title)
        viewModelScope.launch {
            val start = System.currentTimeMillis()
            var ok = false
            try { block(); ok = true }
            catch (e: Throwable) { say(if (e is OutOfMemoryError) "Pas assez de mémoire pour cette photo." else (e.message ?: "Erreur inattendue")) }
            finally {
                busy = null
                if (ok && bandeau && System.currentTimeMillis() - start > 2500) done = title
            }
            if (ok) apres()
        }
    }

    private fun changer(nouvelles: List<Page>) {
        pages = nouvelles
        modifie = true
        doc.enregistrerOrdre(nouvelles)
        proposerNom()
    }

    // ------------------------------------------------------------------ 1.2 : nom propose d'apres le texte

    /** L'utilisateur a-t-il tape lui-meme un nom ? Alors on ne le change plus. */
    private var nomChoisi = etat.getBoolean("nomChoisi", false)
        set(v) { field = v; etat.edit().putBoolean("nomChoisi", v).apply() }
    private var premiereLue: String? = null

    fun changerNom(v: String) { nom = v.take(80); nomChoisi = true }

    /** Lit la premiere page et propose un nom (« Facture EDF – nov 2026 »), si l'utilisateur n'en a pas tape un. */
    private fun proposerNom() {
        val p = pages.firstOrNull() ?: return
        val cle = "${p.id}#${p.version}"
        if (nomChoisi || reglages.photos || premiereLue == cle) return
        premiereLue = cle
        viewModelScope.launch {
            val t = withContext(Dispatchers.IO) {
                runCatching { val b = Images.lire(doc.page(p), 2000); Texte.lire(b).also { b.recycle() } }.getOrDefault("")
            }
            val n = Texte.nomPropose(t)
            if (n != null && !nomChoisi && pages.firstOrNull()?.id == p.id) nom = n
        }
    }

    // ------------------------------------------------------------------ 1.2 : carte recto-verso

    /** Recto puis verso : une seule page A4 avec les deux faces a taille reelle. [scanne] : deja detourees par le scanner. */
    fun ajouterCarte(uris: List<Uri>, scanne: Boolean) {
        if (uris.size < 2) { say("Il faut deux photos : le recto, puis le verso."); return }
        run("Carte recto-verso", bandeau = false) {
            val p = progress()
            val nouvelle = withContext(Dispatchers.IO) {
                val faces = uris.take(2).mapIndexed { i, u ->
                    p(if (i == 0) "Recto" else "Verso", 30 * i)
                    val b = Images.lire(ctx, u, 1600)
                    if (scanne) b else Images.redresser(b, Images.detecter(b)).also { if (it !== b) b.recycle() }
                }
                p("Mise en page A4", 70)
                val page = Carte.page(faces[0], faces[1])
                faces.forEach { it.recycle() }
                doc.ajouter(page, null).also { page.recycle() }
            }
            if (!nomChoisi && pages.isEmpty()) nom = "Carte recto-verso – " + SimpleDateFormat("dd-MM-yyyy", Locale.FRANCE).format(Date())
            changer(pages + nouvelle)
        }
    }

    // ------------------------------------------------------------------ 1.2 : signature

    private val fichierSignature get() = java.io.File(ctx.filesDir, "signature.png")
    var aUneSignature by mutableStateOf(java.io.File(app.filesDir, "signature.png").exists()); private set
    fun signature(): android.graphics.Bitmap? = runCatching { android.graphics.BitmapFactory.decodeFile(fichierSignature.path) }.getOrNull()
    fun garderSignature(b: android.graphics.Bitmap) {
        runCatching { fichierSignature.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        aUneSignature = true
    }
    fun effacerSignature() { fichierSignature.delete(); aUneSignature = false }

    /** Pose la signature sur une page ([x], [y], [largeur] en fractions de la page). */
    fun signer(p: Page, x: Float, y: Float, largeur: Float) = run("Signature", bandeau = false) {
        val sig = signature() ?: throw IllegalStateException("Dessine d'abord ta signature.")
        val s = withContext(Dispatchers.IO) { doc.signer(p, sig, x, y, largeur) }
        sig.recycle()
        changer(pages.map { if (it.id == p.id) s else it })
        say("✍️ Signature posée. Si tu recadres ou tournes cette page ensuite, il faudra la signer à nouveau.")
    }

    // ------------------------------------------------------------------ 1.2 : « Plus… » (proteger, assembler)

    fun proteger(d: DocEnregistre, motDePasse: String) = run("Protection par mot de passe", bandeau = false, apres = { rafraichirDocuments() }) {
        resultat = withContext(Dispatchers.IO) { Export.proteger(ctx, d, motDePasse, progress()) }
        say("🔒 Copie protégée créée. Donne le mot de passe à la personne qui la reçoit, par téléphone plutôt que dans le même mail.")
    }

    fun assembler(docs: List<DocEnregistre>) = run("Assemblage des documents", bandeau = false, apres = { rafraichirDocuments() }) {
        resultat = withContext(Dispatchers.IO) { Export.assembler(ctx, docs, progress()) }
    }

    // ------------------------------------------------------------------ ajout de pages

    /** Pages propres venues du scanner de Google (deja detourees et redressees). */
    fun ajouterScans(uris: List<Uri>) = run("Ajout des pages", bandeau = false) {
        val p = progress()
        val nouvelles = withContext(Dispatchers.IO) {
            uris.mapIndexed { i, u ->
                p("Page ${i + 1} sur ${uris.size}", 100 * i / uris.size)
                val b = Images.lire(ctx, u)
                doc.ajouter(b, null).also { b.recycle() }
            }
        }
        changer(pages + nouvelles)
    }

    /**
     * Photos de la galerie ou de l'appareil photo (sans le scanner de Google) : on cherche la feuille nous-memes
     * et on la redresse. Si la detection se trompe, « Recadrer » permet de placer les coins a la main.
     * Rendu « Photo » (1.1) : plusieurs tirages poses sur la table sont trouves, chacun devient une page a part.
     */
    fun ajouterPhotos(uris: List<Uri>, ouvrirRecadrage: (Page) -> Unit = {}) {
        var nouvelles: List<Page> = emptyList()
        val plusieurs = reglages.photos
        run("Ajout des photos", bandeau = false, apres = { if (nouvelles.size == 1) ouvrirRecadrage(nouvelles[0]) }) {
            val p = progress()
            nouvelles = withContext(Dispatchers.IO) {
                uris.flatMapIndexed { i, u ->
                    p((if (plusieurs) "Recherche des photos" else "Recherche des bords") + " : image ${i + 1} sur ${uris.size}", 100 * i / uris.size)
                    // photos papier : la photo entiere en grand (chaque tirage n en occupe qu une partie)
                    val b = Images.lire(ctx, u, if (plusieurs) 4096 else Images.COTE_MAX)
                    val coins = if (plusieurs) Images.detecterPlusieurs(b) else listOf(Images.detecter(b))
                    coins.map { c -> doc.ajouter(b, c) }.also { b.recycle() }
                }
            }
            changer(pages + nouvelles)
            if (plusieurs && nouvelles.size > uris.size) say("🖼️ ${nouvelles.size} photos trouvées et redressées. Si une photo est mal coupée, touche « Recadrer ».")
            else if (nouvelles.size > 1) say("📐 Les bords ont été trouvés tout seuls. Si une page est mal coupée, touche « Recadrer ».")
        }
    }

    // ------------------------------------------------------------------ retouches

    fun monter(i: Int) { if (i > 0) changer(pages.toMutableList().apply { add(i - 1, removeAt(i)) }) }
    fun descendre(i: Int) { if (i < pages.size - 1) changer(pages.toMutableList().apply { add(i + 1, removeAt(i)) }) }

    /** Retire une page du document (elle peut etre remise tout de suite avec « Remettre »). */
    fun retirer(i: Int) {
        val p = pages.getOrNull(i) ?: return
        retiree?.let { (ancienne, _) -> if (ancienne.id != p.id) doc.oublier(ancienne) }
        retiree = p to i
        changer(pages.toMutableList().apply { removeAt(i) })
    }

    fun remettre() {
        val (p, i) = retiree ?: return
        retiree = null
        changer(pages.toMutableList().apply { add(i.coerceAtMost(size), p) })
    }

    fun tourner(i: Int) {
        val p = pages.getOrNull(i) ?: return
        run("Rotation", bandeau = false) {
            val t = withContext(Dispatchers.IO) { doc.tourner(p) }
            changer(pages.map { if (it.id == p.id) t else it })
        }
    }

    fun recadrer(p: Page, c: Coins, fini: () -> Unit) = run("Redressement de la page", bandeau = false, apres = fini) {
        val r = withContext(Dispatchers.IO) { doc.recadrer(p, c) }
        changer(pages.map { if (it.id == p.id) r else it })
    }

    /** Detection maison des bords sur la photo d'origine (bouton « Trouver les bords »). */
    suspend fun detecter(p: Page): Coins = withContext(Dispatchers.IO) {
        val b = Images.lire(doc.origine(p), 1200)
        if (!reglages.photos) return@withContext Images.detecter(b).also { b.recycle() }
        // photos papier : parmi les tirages trouves, celui qui est le plus pres du cadre actuel de cette page
        val actuel = doc.coins(p) ?: Coins.TOUT
        fun centre(c: Coins) = c.pts.map { it.first }.average() to c.pts.map { it.second }.average()
        val (ax, ay) = centre(actuel)
        Images.detecterPlusieurs(b).minBy { c -> val (x, y) = centre(c); (x - ax) * (x - ax) + (y - ay) * (y - ay) }
            .also { b.recycle() }
    }

    /** Nouveau document : les pages de travail sont oubliees (apres confirmation si elles ne sont pas enregistrees). */
    fun nouveauDocument() {
        doc.toutOublier()
        pages = emptyList(); retiree = null; modifie = false; resultat = null
        nom = nomDuJour(); nomChoisi = false; premiereLue = null
    }

    // ------------------------------------------------------------------ reglages et enregistrement

    fun changerReglages(r: Reglages) { reglages = r; r.save(ctx) }

    fun enregistrer() {
        if (pages.isEmpty()) return
        echeance = null
        val r = reglages
        run(when { r.photos -> "Enregistrement des photos"; r.pdf -> "Création du PDF"; else -> "Création des images" },
            apres = { rafraichirDocuments() }) {
            val pr = progress()
            val fichiers = pages.map { doc.page(it) }
            val res = withContext(Dispatchers.IO) { Export.enregistrer(ctx, fichiers, nom, r) { e, pct -> pr(e, pct * 8 / 10) } }
            // 1.2 : le texte est lu (sur le telephone) pour pouvoir retrouver le document en tapant un mot
            if (!r.photos) withContext(Dispatchers.IO) {
                val t = StringBuilder()
                fichiers.forEachIndexed { i, f ->
                    pr("Lecture du texte (pour la recherche) : page ${i + 1} sur ${fichiers.size}", 80 + 20 * i / fichiers.size)
                    runCatching { val b = Images.lire(f, 2000); t.append(Texte.lire(b)).append(' '); b.recycle() }
                }
                res.uris.forEach { Texte.garder(ctx, it, t.toString()) }
                // 1.5 : rangé tout seul dans un dossier, et date limite repérée (« à payer avant le... »)
                val d = Texte.dossier(t.toString())
                res.uris.forEach { Texte.garderDossier(ctx, it, d) }
                echeance = Texte.echeance(t.toString())
            } else withContext(Dispatchers.IO) { res.uris.forEach { Texte.garderDossier(ctx, it, "Photos") } }
            modifie = false
            resultat = res
        }
    }

    // ------------------------------------------------------------------ 1.5

    /** Ouvert par le raccourci « Scanner » de l'ecran d'accueil. */
    var demandeScan by mutableStateOf(false)

    /** Adresse du contact habituel choisi pour l'envoi en cours (null = l'appli de mail demande). */
    var destinataire: String? = null; private set

    var habituels by mutableStateOf(com.jmdargere.scansmart.data.Habituels.liste(app)); private set
    fun ajouterHabituel(nom: String, mail: String) {
        val l = habituels.filter { it.mail != mail.trim() } + com.jmdargere.scansmart.data.Habituel(nom.trim().ifEmpty { mail.trim() }, mail.trim())
        habituels = l; com.jmdargere.scansmart.data.Habituels.enregistrer(ctx, l)
    }
    fun retirerHabituel(h: com.jmdargere.scansmart.data.Habituel) {
        val l = habituels - h
        habituels = l; com.jmdargere.scansmart.data.Habituels.enregistrer(ctx, l)
    }

    /** Envoi par mail en attente du choix du destinataire (contacts habituels). */
    var mailEnAttente by mutableStateOf<Triple<List<Uri>, Boolean, String>?>(null)
    /** Par mail : s'il y a des contacts habituels, on demande d'abord a qui (sinon l'appli de mail s'ouvre directement). */
    fun envoyerParMail(uris: List<Uri>, pdf: Boolean, sujet: String) {
        if (habituels.isEmpty()) preparerEnvoi(uris, pdf, sujet, true) else mailEnAttente = Triple(uris, pdf, sujet)
    }
    fun choisirDestinataire(a: String?) {
        val m = mailEnAttente ?: return
        mailEnAttente = null
        preparerEnvoi(m.first, m.second, m.third, true, a)
    }

    /** Le bouton « Scanner » a-t-il deja ete pose sur l'ecran d'accueil du telephone ? */
    var raccourciPose by mutableStateOf(app.getSharedPreferences("reglages", Context.MODE_PRIVATE).getBoolean("raccourci", false)); private set
    fun noterRaccourci() { raccourciPose = true; ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit().putBoolean("raccourci", true).apply() }

    /** Date limite trouvee dans le document qui vient d'etre enregistre (pour proposer un rappel). */
    var echeance by mutableStateOf<Long?>(null)
    fun programmerRappel(ech: Long, titre: String) {
        val quand = com.jmdargere.scansmart.data.Rappels.programmer(ctx, ech, titre)
        say("🔔 Rappel prévu ${com.jmdargere.scansmart.data.Rappels.date(quand)}.")
        echeance = null
    }

    /** Le dossier de chaque document (classement automatique). */
    var dossiers by mutableStateOf<Map<String, String>>(emptyMap()); private set

    /** Copie prete a partir (l'ecran ouvre alors le mail ou le partage). */
    var envoi by mutableStateOf<com.jmdargere.scansmart.data.Envoi?>(null)

    /**
     * 1.1 : la taille choisie ne sert qu'a l'envoi. Si le document est plus gros, une copie reduite est preparee
     * (l'original de bonne qualite reste sur le telephone).
     */
    /** 1.6 : l'envoi en cours part directement par WhatsApp. */
    var envoiWhatsapp by mutableStateOf(false)

    fun preparerEnvoi(uris: List<Uri>, pdf: Boolean, sujet: String, parMail: Boolean, a: String? = null, whatsapp: Boolean = false) {
        if (uris.isEmpty()) return
        destinataire = a
        envoiWhatsapp = whatsapp
        run("Préparation de l'envoi", bandeau = false) {
            val e = withContext(Dispatchers.IO) {
                Export.copiePourEnvoi(ctx, uris, pdf, sujet, reglages.octetsMax, parMail, progress())
            }
            if (e.tropGros) say("⚠️ Même réduite au maximum, la copie fait ${com.jmdargere.scansmart.data.fmtBytes(e.octets)}. Essaie d'enlever des pages.")
            else if (e.reduite) say("📉 Copie réduite à ${com.jmdargere.scansmart.data.fmtBytes(e.octets)} pour l'envoi. L'original de bonne qualité reste sur le téléphone.")
            envoi = e
        }
    }

    /** 1.2 : le texte de chaque document (pour la recherche), lu une fois au chargement de la liste. */
    var textes by mutableStateOf<Map<String, String>>(emptyMap()); private set

    /**
     * 1.4 : mettre un document enregistre a la corbeille d'Android (jamais de suppression directe) :
     * Android demande confirmation, et le document reste recuperable pendant 30 jours.
     */
    fun mettreCorbeille(d: DocEnregistre, lancer: (android.content.IntentSender) -> Unit) {
        if (d.pdf) {
            // un PDF n'est pas un « media » pour Android (pas de demande systeme) ; il a ete cree par l'appli, qui peut donc
            // le placer elle-meme dans la corbeille d'Android (meme corbeille, 30 jours). La confirmation est demandee avant.
            val ok = runCatching {
                ctx.contentResolver.update(d.uri, android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.IS_TRASHED, 1)
                }, null, null) > 0
            }.getOrDefault(false)
            if (ok) apresCorbeille(true)
            else say("Impossible de mettre ce document à la corbeille ici : passe par l'appli Fichiers du téléphone.")
            return
        }
        runCatching { android.provider.MediaStore.createTrashRequest(ctx.contentResolver, listOf(d.uri), true) }
            .onSuccess { lancer(it.intentSender) }
            .onFailure { say("Impossible de mettre ce document à la corbeille ici : passe par l'appli Fichiers du téléphone.") }
    }

    fun apresCorbeille(ok: Boolean) {
        if (!ok) return
        say("🗑️ Mis à la corbeille : récupérable pendant 30 jours (Galerie ou appli Fichiers › Corbeille).")
        rafraichirDocuments()
    }

    fun rafraichirDocuments() {
        viewModelScope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { Export.liste(ctx, 200) }.getOrDefault(emptyList()) }
            documents = l
            textes = withContext(Dispatchers.IO) { l.associate { it.uri.toString() to Texte.simple(Texte.texte(ctx, it.uri)) } }
            dossiers = withContext(Dispatchers.IO) {
                l.associate { d ->
                    d.uri.toString() to (Texte.dossierGarde(ctx, d.uri)
                        ?: if (d.nom.contains("photo", true) && !d.pdf) "Photos" else Texte.dossier(Texte.texte(ctx, d.uri)))
                }
            }
        }
    }

    /** Les documents qui contiennent ce mot (dans le nom ou dans le texte lu). */
    fun rechercher(mot: String): List<DocEnregistre> {
        val q = Texte.simple(mot.trim())
        if (q.isEmpty()) return documents
        return documents.filter { Texte.simple(it.nom).contains(q) || (textes[it.uri.toString()] ?: "").contains(q) }
    }

    // ------------------------------------------------------------------ mise a jour

    /** Telecharge la nouvelle version et lance l'installation (sans passer par le navigateur). */
    fun installerMiseAJour(ouvrirLien: () -> Unit) = run("Mise à jour", bandeau = false) {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val f = MiseAJour.telecharger(ctx, progress())
                MiseAJour.installer(ctx, f)
            }.isSuccess
        }
        if (!ok) { say("Le téléchargement n'a pas marché : on essaie avec le navigateur."); ouvrirLien() }
    }

    fun verifierMiseAJour(forcer: Boolean) {
        viewModelScope.launch {
            val v = withContext(Dispatchers.IO) { MiseAJour.verifier(ctx, forcer) }
            nouvelleVersion = v
            if (forcer && v == null) say("👍 Tu as déjà la dernière version (${BuildConfig.VERSION_NAME})")
        }
    }
}

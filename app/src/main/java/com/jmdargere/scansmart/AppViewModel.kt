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
        nom = nomDuJour()
    }

    // ------------------------------------------------------------------ reglages et enregistrement

    fun changerReglages(r: Reglages) { reglages = r; r.save(ctx) }

    fun enregistrer() {
        if (pages.isEmpty()) return
        val r = reglages
        run(when { r.photos -> "Enregistrement des photos"; r.pdf -> "Création du PDF"; else -> "Création des images" },
            apres = { rafraichirDocuments() }) {
            val res = withContext(Dispatchers.IO) { Export.enregistrer(ctx, pages.map { doc.page(it) }, nom, r, progress()) }
            modifie = false
            resultat = res
        }
    }

    /** Copie prete a partir (l'ecran ouvre alors le mail ou le partage). */
    var envoi by mutableStateOf<com.jmdargere.scansmart.data.Envoi?>(null)

    /**
     * 1.1 : la taille choisie ne sert qu'a l'envoi. Si le document est plus gros, une copie reduite est preparee
     * (l'original de bonne qualite reste sur le telephone).
     */
    fun preparerEnvoi(uris: List<Uri>, pdf: Boolean, sujet: String, parMail: Boolean) {
        if (uris.isEmpty()) return
        run("Préparation de l'envoi", bandeau = false) {
            val e = withContext(Dispatchers.IO) {
                Export.copiePourEnvoi(ctx, uris, pdf, sujet, reglages.octetsMax, parMail, progress())
            }
            if (e.tropGros) say("⚠️ Même réduite au maximum, la copie fait ${com.jmdargere.scansmart.data.fmtBytes(e.octets)}. Essaie d'enlever des pages.")
            else if (e.reduite) say("📉 Copie réduite à ${com.jmdargere.scansmart.data.fmtBytes(e.octets)} pour l'envoi. L'original de bonne qualité reste sur le téléphone.")
            envoi = e
        }
    }

    fun rafraichirDocuments() {
        viewModelScope.launch { documents = withContext(Dispatchers.IO) { runCatching { Export.liste(ctx) }.getOrDefault(emptyList()) } }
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

package com.jmdargere.scansmart.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.BuildConfig
import com.jmdargere.scansmart.data.DocEnregistre
import com.jmdargere.scansmart.data.MiseAJour
import com.jmdargere.scansmart.data.Reglages
import com.jmdargere.scansmart.data.Resultat
import com.jmdargere.scansmart.data.fmtBytes
import com.jmdargere.scansmart.data.fmtMo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Les ecrans de l'appli. */
enum class Ecran { ACCUEIL, PAGES, RECADRER, MANUEL, REGLAGES }

@Composable
fun ScanSmartApp(vm: AppViewModel) {
    val ctx = LocalContext.current
    // version d'essai terminee : un seul ecran, pour obtenir la version complete
    val joursEssai = remember { com.jmdargere.scansmart.data.Essai.joursRestants(ctx) }
    if (com.jmdargere.scansmart.data.Essai.actif && joursEssai == 0) { EssaiTermine(); return }
    var ecran by rememberSaveable { mutableStateOf(Ecran.ACCUEIL) }
    var pageARecadrer by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var choixTaille by remember { mutableStateOf(false) }
    // 1.6 : aide « ? », fiche « Nouveautes » (une fois apres une mise a jour), presentation animee (tout premier demarrage)
    var aide by remember { mutableStateOf(false) }
    var nouveautes by remember { mutableStateOf(false) }
    var presentation by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val prefs = ctx.getSharedPreferences("accueil", android.content.Context.MODE_PRIVATE)
        val vu = prefs.getInt("nouveautes", 0)
        val misAJour = runCatching {
            val i = ctx.packageManager.getPackageInfo(ctx.packageName, 0); i.lastUpdateTime - i.firstInstallTime > 60_000
        }.getOrDefault(false)
        val neuve = vu == 0 && !misAJour
        if (vu < BuildConfig.VERSION_CODE) {
            prefs.edit().putInt("nouveautes", BuildConfig.VERSION_CODE).apply()
            if (!neuve) nouveautes = true
        }
        if (!prefs.contains("presentation_vue")) {
            prefs.edit().putBoolean("presentation_vue", true).apply()
            if (neuve) { presentation = true; nouveautes = false }
        }
    }

    fun recadrer(id: String) { pageARecadrer = id; ecran = Ecran.RECADRER }

    // ---------------------------------------------------------------- appareil photo de secours
    var photoEnCours by rememberSaveable { mutableStateOf<String?>(null) }
    val appareil = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val chemin = photoEnCours
        if (ok && chemin != null) {
            val f = File(chemin)
            vm.ajouterPhotos(listOf(Uri.fromFile(f))) { recadrer(it.id) }
            ecran = Ecran.PAGES
        }
    }
    fun prendrePhoto() {
        val f = File(ctx.cacheDir, "photo_${System.currentTimeMillis()}.jpg")
        photoEnCours = f.absolutePath
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fichiers", f)
        runCatching { appareil.launch(uri) }.onFailure {
            Toast.makeText(ctx, "Pas d'appareil photo disponible.", Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------- scanner de Google
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val res = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
            val uris = res?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) { vm.ajouterScans(uris); ecran = Ecran.PAGES }
        }
    }
    fun scanner() {
        // Photos papier : l'appareil photo, puis Scan Smart trouve chaque tirage pose sur la table
        if (vm.reglages.photos) { prendrePhoto(); return }
        val act = ctx as? Activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            // 1.1 : mode de base (recadrage, rotation) SANS les filtres de Google : l'image reste naturelle,
            // c'est Scan Smart qui applique le rendu choisi (Document / Naturel / Photo)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(act)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                // pas de services Google (ou module pas encore installe, sans Internet) : appareil photo + detection maison
                vm.message = "Le scanner de Google n'est pas disponible : on prend une photo, et Scan Smart trouve les bords."
                prendrePhoto()
            }
    }

    // ---------------------------------------------------------------- galerie
    val galerie = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) { vm.ajouterPhotos(uris) { recadrer(it.id) }; ecran = Ecran.PAGES }
    }
    fun galerie() = galerie.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    // ---------------------------------------------------------------- 1.2 : carte recto-verso
    val carteScan = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uris = GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) { vm.ajouterCarte(uris, scanne = true); ecran = Ecran.PAGES }
        }
    }
    val carteGalerie = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(2)) { uris ->
        if (uris.isNotEmpty()) { vm.ajouterCarte(uris, scanne = false); ecran = Ecran.PAGES }
    }
    fun carte() {
        val act = ctx as? Activity ?: return
        Toast.makeText(ctx, "Prends le RECTO de la carte, puis le VERSO.", Toast.LENGTH_LONG).show()
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(2)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE).build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(act)
            .addOnSuccessListener { carteScan.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                vm.message = "Le scanner de Google n'est pas disponible : choisis la photo du recto puis celle du verso."
                carteGalerie.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
    }

    // ---------------------------------------------------------------- 1.2 : photos papier (depuis l'accueil)
    fun photosPapier() {
        vm.changerReglages(vm.reglages.copy(rendu = com.jmdargere.scansmart.data.Rendu.PHOTO))
        prendrePhoto()
    }

    /** Nouveau document : on demande seulement si des pages ne sont pas encore enregistrees. */
    fun nouveau(ensuite: () -> Unit) {
        if (vm.pages.isNotEmpty() && vm.modifie) {
            confirm = Confirm("Commencer un nouveau document ?",
                "Le document en cours (${pluriel(vm.pages.size, "page")}) n'est pas encore enregistré : ses pages seront oubliées.",
                "Nouveau document") { vm.nouveauDocument(); ensuite() }
        } else { vm.nouveauDocument(); ensuite() }
    }

    BackHandler(ecran != Ecran.ACCUEIL) {
        ecran = if (ecran == Ecran.RECADRER) Ecran.PAGES else Ecran.ACCUEIL
    }

    Column(Modifier.fillMaxSize().background(Fond)) {
        // bandeau bleu (comme Clean Smart)
        Bandeau(
            titre = when (ecran) {
                Ecran.ACCUEIL -> "Scan Smart"
                Ecran.PAGES -> "Mon document"
                Ecran.RECADRER -> "Recadrer la page"
                Ecran.MANUEL -> "Mode d'emploi"
                Ecran.REGLAGES -> "Réglages"
            },
            retour = if (ecran == Ecran.ACCUEIL) null else ({ ecran = if (ecran == Ecran.RECADRER) Ecran.PAGES else Ecran.ACCUEIL }),
            aide = if (ecran == Ecran.MANUEL) null else ({ aide = true }),
        )
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
            when (ecran) {
                Ecran.ACCUEIL -> Accueil(vm,
                    scanner = { nouveau {
                        // un scan normal repart en rendu Naturel si on etait reste en Photo
                        if (vm.reglages.photos) vm.changerReglages(vm.reglages.copy(rendu = com.jmdargere.scansmart.data.Rendu.NATUREL))
                        scanner()
                    } },
                    galerie = { nouveau {
                        if (vm.reglages.photos) vm.changerReglages(vm.reglages.copy(rendu = com.jmdargere.scansmart.data.Rendu.NATUREL))
                        galerie()
                    } },
                    carte = { nouveau {
                        if (vm.reglages.photos) vm.changerReglages(vm.reglages.copy(rendu = com.jmdargere.scansmart.data.Rendu.NATUREL))
                        carte()
                    } },
                    photosPapier = { nouveau { photosPapier() } },
                    continuer = { ecran = Ecran.PAGES },
                    manuel = { ecran = Ecran.MANUEL },
                    reglages = { ecran = Ecran.REGLAGES })
                Ecran.PAGES -> PagesEcran(vm,
                    scanner = { scanner() },
                    galerie = { galerie() },
                    recadrer = { recadrer(it) },
                    taille = { choixTaille = true })
                Ecran.RECADRER -> {
                    val p = vm.pages.firstOrNull { it.id == pageARecadrer }
                    if (p == null) LaunchedEffect(Unit) { ecran = Ecran.PAGES }
                    else Recadrage(vm, p) { ecran = Ecran.PAGES }
                }
                Ecran.MANUEL -> Manual()
                Ecran.REGLAGES -> ReglagesEcran(vm)
            }
        }
    }

    if (aide) AideDialog(texteAide(ecran), if (ecran == Ecran.MANUEL) null else ({ ecran = Ecran.MANUEL }), { aide = false })
    if (presentation) PresentationDialog { presentation = false }
    else if (nouveautes) NouveautesDialog { nouveautes = false }
    vm.busy?.let { BusyDialog(it) }
    vm.done?.let { DoneDialog(it) { vm.done = null } }
    confirm?.let { ConfirmDialog(it) { confirm = null } }
    if (choixTaille) Dialog(onDismissRequest = { choixTaille = false }) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(20.dp)) {
                ChoixTaille(vm.reglages) { vm.changerReglages(it) }
                Gap(10)
                BigButton("OK", color = Vert) { choixTaille = false }
            }
        }
    }
    vm.resultat?.takeIf { vm.busy == null && vm.done == null && vm.envoi == null && vm.mailEnAttente == null }?.let { r ->
        ResultatDialog(vm, r, vm.reglages.tailleMo,
            envoyer = { mail ->
                val sujet = r.nom.substringBeforeLast(".pdf").substringBeforeLast(".jpg")
                if (mail) vm.envoyerParMail(r.uris, r.pdf, sujet) else vm.preparerEnvoi(r.uris, r.pdf, sujet, false)
            },
            onNouveau = { vm.nouveauDocument(); ecran = Ecran.ACCUEIL }) { vm.resultat = null; vm.echeance = null }
    }
    // 1.5 : a qui envoyer ? (contacts habituels)
    if (vm.mailEnAttente != null) ChoixDestinataire(vm)
    vm.envoi?.let { e ->
        LaunchedEffect(e) {
            if (e.parMail) Partage.envoyerMail(ctx, e.uris, e.pdf, e.sujet, vm.destinataire)
            else if (vm.envoiWhatsapp) Partage.whatsapp(ctx, e.uris, e.pdf, e.sujet)
            else Partage.partager(ctx, e.uris, e.pdf, e.sujet)
            vm.envoiWhatsapp = false
            vm.envoi = null
        }
    }
    // 1.5 : ouvert par le raccourci « Scanner » de l'ecran d'accueil du telephone
    LaunchedEffect(vm.demandeScan) {
        if (vm.demandeScan) {
            vm.demandeScan = false
            ecran = Ecran.ACCUEIL
            nouveau {
                if (vm.reglages.photos) vm.changerReglages(vm.reglages.copy(rendu = com.jmdargere.scansmart.data.Rendu.NATUREL))
                scanner()
            }
        }
    }
    vm.message?.let { m ->
        LaunchedEffect(m) { Toast.makeText(ctx, m, Toast.LENGTH_LONG).show(); vm.message = null }
    }
}

/** Bandeau bleu du haut, avec la fleche de retour. */
@Composable
fun Bandeau(titre: String, retour: (() -> Unit)?, aide: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Bleu).statusBarsPadding().height(60.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (retour != null) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = retour), contentAlignment = Alignment.Center) {
                Text("←", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        } else Spacer(Modifier.width(12.dp))
        Text(titre, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        // 1.6 : le petit « ? » : a quoi sert cet ecran
        if (aide != null) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.22f)).clickable(onClick = aide),
                contentAlignment = Alignment.Center) { Text("?", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black) }
            Spacer(Modifier.width(8.dp))
        }
    }
}

fun pluriel(n: Int, mot: String) = if (n > 1) "$n ${mot}s" else "$n $mot"

// ==================================================================== accueil

@Composable
fun Accueil(vm: AppViewModel, scanner: () -> Unit, galerie: () -> Unit, carte: () -> Unit, photosPapier: () -> Unit,
            continuer: () -> Unit, manuel: () -> Unit, reglages: () -> Unit) {
    val ctx = LocalContext.current
    var plus by remember { mutableStateOf(false) }
    var souci by remember { mutableStateOf(false) }
    var aPropos by remember { mutableStateOf(false) }
    var revoir by remember { mutableStateOf(false) }
    var recherche by rememberSaveable { mutableStateOf("") }
    var dossier by rememberSaveable { mutableStateOf<String?>(null) }
    if (plus) PlusDialog(vm) { plus = false }
    // 1.4 : mettre un document a la corbeille d'Android (Android affiche sa propre confirmation)
    val corbeille = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.apresCorbeille(r.resultCode == Activity.RESULT_OK)
    }
    // pour un PDF, c'est l'appli qui demande confirmation (Android ne le fait que pour les images)
    var aJeter by remember { mutableStateOf<DocEnregistre?>(null) }
    aJeter?.let { d ->
        ConfirmDialog(Confirm("Mettre à la corbeille ?",
            "« ${d.nom} » va dans la corbeille du téléphone. Tu pourras le récupérer pendant 30 jours (appli Fichiers › Corbeille).",
            "Corbeille") { vm.mettreCorbeille(d) {} }) { aJeter = null }
    }
    if (souci) SouciDialog { souci = false }
    if (aPropos) AProposDialog(presentation = { revoir = true }, manuel = manuel) { aPropos = false }
    if (revoir) PresentationDialog { revoir = false }
    LazyColumn(contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        vm.nouvelleVersion?.let { v ->
            // 1.6 : ce que la nouvelle version apporte
            MiseAJour.notes(ctx)?.let { n ->
                item { Text("✨ Quoi de neuf : $n", color = Texte, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
            }
            item {
                CatTile("🆕", "Nouvelle version $v disponible",
                    "Touche ici : elle se télécharge et s'installe toute seule (Android te demande juste « Mettre à jour »)",
                    "", "", Orange, Modifier.fillMaxWidth()) {
                    vm.installerMiseAJour {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MiseAJour.lienApk))) }
                    }
                }
            }
        }
        // l'essai : une simple ligne fine (la toucher ouvre les coordonnees pour la version complete)
        if (com.jmdargere.scansmart.data.Essai.actif) item {
            val jours = remember { com.jmdargere.scansmart.data.Essai.joursRestants(ctx) }
            Text("🎁 Version d'essai · ${pluriel(jours, "jour")} restant${if (jours > 1) "s" else ""}  ›",
                color = if (jours <= 5) Rouge else Violet, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { souci = true }.padding(vertical = 4.dp))
        }
        if (vm.pages.isNotEmpty()) item {
            CatTile("📄", "Continuer mon document",
                pluriel(vm.pages.size, "page") + if (vm.modifie) " · pas encore enregistré" else " · déjà enregistré",
                "", "", Bleu, Modifier.fillMaxWidth(), onClick = continuer)
        }
        item {
            CatTile("📷", if (vm.pages.isEmpty()) "Scanner un document" else "Scanner un nouveau document",
                "Pose la feuille à plat, l'appli trouve les bords et la redresse. Plusieurs pages à la suite ? Pas de souci.",
                "", "", Vert, Modifier.fillMaxWidth().height(170.dp), onClick = scanner)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CatTile("🖼️", "Photos de la galerie", "Transformer des photos en document", "", "", Pourpre,
                    Modifier.weight(1f), onClick = galerie)
                CatTile("🪪", "Carte recto-verso", "Carte d'identité, Vitale, permis : les 2 faces sur une page", "", "", Bleu,
                    Modifier.weight(1f), onClick = carte)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CatTile("📸", "Photos papier", "Tes vieux tirages, plusieurs à la fois", "", "", Orange,
                    Modifier.weight(1f), onClick = photosPapier)
                CatTile("⚙️", "Réglages d'envoi", (if (vm.reglages.tailleMo <= 0f) "Pas de limite" else fmtMo(vm.reglages.tailleMo) + " par mail") +
                        if (vm.habituels.isEmpty()) " · contacts habituels" else " · ${pluriel(vm.habituels.size, "contact")}",
                    "", "", Turquoise, Modifier.weight(1f), onClick = reglages)
            }
        }
        if (vm.documents.isNotEmpty()) {
            item { SectionTitle("📂 Mes documents") }
            // 1.2 : retrouver un document en tapant un mot (dans son nom ou dans son texte)
            if (vm.documents.size >= 3) item {
                OutlinedTextField(recherche, { recherche = it.take(40) }, singleLine = true,
                    placeholder = { Text("🔍 Rechercher un mot (EDF, mutuelle…)") }, modifier = Modifier.fillMaxWidth())
            }
            // 1.5 : les dossiers (classement automatique d'apres le texte lu)
            val parDossier = vm.documents.groupBy { vm.dossiers[it.uri.toString()] ?: "Autres" }
            if (parDossier.size >= 2) item {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Puce("Tous (${vm.documents.size})", dossier == null) { dossier = null } }
                    items(com.jmdargere.scansmart.data.Texte.DOSSIERS.filter { parDossier.containsKey(it) }) { nomD ->
                        Puce("${com.jmdargere.scansmart.data.Texte.EMOJI[nomD] ?: "📁"} $nomD (${parDossier[nomD]?.size ?: 0})", dossier == nomD) {
                            dossier = if (dossier == nomD) null else nomD
                        }
                    }
                }
            }
            val base = if (recherche.isBlank()) vm.documents else vm.rechercher(recherche)
            val liste = base.filter { dossier == null || (vm.dossiers[it.uri.toString()] ?: "Autres") == dossier }
                .let { if (recherche.isBlank() && dossier == null) it.take(30) else it }
            if (recherche.isNotBlank() && liste.isEmpty()) item {
                Text("Aucun document ne contient « ${recherche.trim()} ».", color = Gris, fontSize = 15.sp, modifier = Modifier.padding(4.dp))
            }
            items(liste, key = { it.uri.toString() }) { d ->
                LigneDocument(d, whatsapp = { vm.preparerEnvoi(listOf(d.uri), d.pdf, d.nom.substringBeforeLast('.'), false, whatsapp = true) }, jeter = { if (d.pdf) aJeter = d else vm.mettreCorbeille(d) { s -> corbeille.launch(IntentSenderRequest.Builder(s).build()) } }) { mail ->
                    if (mail) vm.envoyerParMail(listOf(d.uri), d.pdf, d.nom.substringBeforeLast('.'))
                    else vm.preparerEnvoi(listOf(d.uri), d.pdf, d.nom.substringBeforeLast('.'), false)
                }
            }
            item {
                Text("Plus… (protéger par mot de passe, assembler des PDF) ›", color = Violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { plus = true }.padding(8.dp))
            }
            item {
                Text("Ils sont gardés en bonne qualité dans le téléphone : Documents › Scan Smart (PDF), albums « Scan Smart » et « Photos numérisées » de la galerie (images). Seule la copie envoyée est réduite.",
                    color = Gris, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        // 1.5 : un bouton « Scanner » sur l'ecran d'accueil du telephone (propose tant qu'il n'est pas pose)
        if (!vm.raccourciPose) item {
            Text("📌 Mettre un bouton « Scanner » sur l'écran du téléphone ›", color = Violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { poserRaccourci(ctx, vm) }.padding(8.dp))
        }
        item {
            Gap(6)
            BigButton("📖 Mode d'emploi", color = Carte2, onClick = manuel)
        }
        item {
            Text("💬 Un souci ? Écris-moi", color = Gris, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { souci = true }.padding(top = 6.dp, bottom = 2.dp))
        }
        item {
            Text("ℹ️ À propos · présentation", color = Gris, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { aPropos = true }.padding(top = 2.dp, bottom = 2.dp))
        }
        item {
            Text("Version ${BuildConfig.VERSION_NAME} · Vérifier les mises à jour", color = Gris, fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { vm.verifierMiseAJour(true) }.padding(10.dp))
        }
    }
}

@Composable
fun LigneDocument(d: DocEnregistre, whatsapp: () -> Unit, jeter: () -> Unit, envoyer: (parMail: Boolean) -> Unit) {
    val ctx = LocalContext.current
    val date = remember(d.date) { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(d.date)) }
    BoxCard(onClick = { Partage.ouvrir(ctx, d.uri, d.pdf) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (d.pdf) "📄" else "🖼️", fontSize = 30.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(d.nom, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Texte)
                Text("${fmtBytes(d.octets)} · $date", color = Gris, fontSize = 13.sp)
            }
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Violet)
                .clickable { envoyer(true) },
                contentAlignment = Alignment.Center) { Text("✉️", fontSize = 22.sp) }
            Spacer(Modifier.width(6.dp))
            // 1.6 : WhatsApp directement
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF25D366))
                .clickable(onClick = whatsapp),
                contentAlignment = Alignment.Center) { Text("💬", fontSize = 22.sp) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Carte2)
                .clickable { envoyer(false) },
                contentAlignment = Alignment.Center) { Text("📤", fontSize = 22.sp) }
            Spacer(Modifier.width(6.dp))
            // 1.4 : corbeille d'Android (recuperable 30 jours), Android demande confirmation
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Rouge.copy(alpha = 0.12f))
                .clickable(onClick = jeter),
                contentAlignment = Alignment.Center) { Text("🗑️", fontSize = 20.sp) }
        }
    }
}

// ==================================================================== reglages

/** Taille pour l'envoi : 1 / 2 / 5 / 10 Mo, une autre valeur, ou pas de limite (1.1 : seule la copie envoyee est reduite). */
@Composable
fun ChoixTaille(r: Reglages, changer: (Reglages) -> Unit) {
    Text("Taille pour l'envoi", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Texte)
    Text("Quand tu envoies par mail ou WhatsApp, une copie est réduite à cette taille (2 Mo passe par tous les mails). La version de bonne qualité reste toujours dans le téléphone.",
        color = Gris, fontSize = 14.sp, lineHeight = 19.sp)
    Gap(10)
    val choix = listOf(1f, 2f, 5f, 10f)
    var libre by remember { mutableStateOf(if (r.tailleMo > 0f && r.tailleMo !in choix) fmtMo(r.tailleMo).removeSuffix(" Mo") else "") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choix.forEach { mo ->
            Pastille(fmtMo(mo), r.tailleMo == mo, Modifier.weight(1f)) { libre = ""; changer(r.copy(tailleMo = mo)) }
        }
    }
    Gap(8)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(libre, { t ->
            libre = t.filter { it.isDigit() || it == ',' || it == '.' }.take(5)
            libre.replace(',', '.').toFloatOrNull()?.takeIf { it in 0.2f..100f }?.let { changer(r.copy(tailleMo = it)) }
        }, label = { Text("Autre (en Mo)") }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f))
        Pastille("Sans limite", r.tailleMo <= 0f, Modifier.weight(1f)) { libre = ""; changer(r.copy(tailleMo = 0f)) }
    }
}

/** Petite case a choisir (bleue quand elle est choisie). */
@Composable
fun Pastille(texte: String, choisie: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (choisie) Violet else Carte2)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(texte, color = if (choisie) Color.White else Texte, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun ReglagesEcran(vm: AppViewModel) {
    LazyColumn(contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 24.dp)) {
        item { BoxCard { ChoixTaille(vm.reglages) { vm.changerReglages(it) } } }
        item {
            BoxCard {
                Text("Enregistrer en", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Texte)
                Gap(8)
                ChoixFormat(vm.reglages) { vm.changerReglages(it) }
            }
        }
        item {
            BoxCard {
                Text("Rendu des pages", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Texte)
                Gap(8)
                ChoixRendu(vm.reglages) { vm.changerReglages(it) }
            }
        }
        // 1.5 : contacts habituels et bouton « Scanner » sur l'ecran du telephone
        item { BoxCard { ContactsHabituels(vm) } }
        item {
            val ctx = LocalContext.current
            BoxCard {
                Text("📌 Bouton « Scanner »", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Texte)
                Text("Pose un bouton sur l'écran d'accueil du téléphone : un seul appui ouvre directement le scanner. " +
                    "Tu peux aussi garder le doigt sur l'icône de Scan Smart et choisir « Scanner ».", color = Gris, fontSize = 14.sp, lineHeight = 19.sp)
                Gap(8)
                BigButton("📌 Poser le bouton « Scanner »", color = Bleu) { poserRaccourci(ctx, vm) }
            }
        }
    }
}

// ==================================================================== apres l'enregistrement

@Composable
fun ResultatDialog(vm: AppViewModel, r: Resultat, taille: Float, envoyer: (parMail: Boolean) -> Unit, onNouveau: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var ajout by remember { mutableStateOf(false) }
    if (ajout) AjoutHabituelDialog(vm) { ajout = false }
    Dialog(onDismissRequest = onClose) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(20.dp).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("✅", fontSize = 44.sp)
                Text("C'est enregistré !", fontWeight = FontWeight.Black, fontSize = 22.sp, color = Vert)
                Gap(6)
                Text(r.nom, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Texte, textAlign = TextAlign.Center)
                Text("${pluriel(r.pages, if (r.ou.contains("Photos")) "photo" else "page")} · ${fmtBytes(r.octets)}", color = Gris, fontSize = 15.sp)
                Text("Version de bonne qualité gardée dans : ${r.ou}", color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center)
                Gap(4)
                Text(if (r.nom.contains("(protégé)")) "Protégé par mot de passe : il part tel quel (il ne peut pas être réduit)."
                    else "Pour l'envoi, une copie plus légère est préparée toute seule (${if (taille <= 0f) "sans limite" else fmtMo(taille)}).",
                    color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center)
                // 1.5 : date limite reperee dans le document : rappel la veille
                vm.echeance?.let { ech -> Gap(10); CarteEcheance(vm, ech, r.nom.substringBeforeLast('.')) }
                Gap(14)
                BigButton(if (vm.habituels.isEmpty()) "✉️ Envoyer par mail" else "✉️ Envoyer par mail à…", color = Violet) { envoyer(true) }
                if (vm.habituels.isEmpty()) Text("➕ Tu envoies souvent au même endroit ? Ajoute un contact habituel", color = Violet,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable { ajout = true }.padding(6.dp))
                Gap(8)
                BigButton("💬 Envoyer par WhatsApp", color = Color(0xFF25D366)) {
                    vm.preparerEnvoi(r.uris, r.pdf, r.nom.substringBeforeLast(".pdf").substringBeforeLast(".jpg"), false, whatsapp = true)
                }
                Gap(8)
                BigButton("📤 Autres applis (Drive, Messages…)", color = Turquoise) { envoyer(false) }
                Gap(8)
                BigButton("👁️ Ouvrir", color = Carte2) { Partage.ouvrir(ctx, r.uris[0], r.pdf) }
                Gap(8)
                BigButton("📄 Nouveau document", color = Vert) { onClose(); onNouveau() }
                TextButton(onClick = onClose) { Text("Fermer", color = Gris, fontSize = 16.sp) }
            }
        }
    }
}

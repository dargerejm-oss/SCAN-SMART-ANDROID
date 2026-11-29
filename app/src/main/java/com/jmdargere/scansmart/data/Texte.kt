package com.jmdargere.scansmart.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Calendar

/**
 * 1.2 : le texte des documents, lu SUR le telephone (ML Kit, modele integre a l'appli : rien n'est envoye).
 * Sert a retrouver un document en tapant un mot, et a proposer un nom (« Facture EDF – nov 2026 »).
 */
object Texte {

    private val lecteur by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Lit le texte d'une page (vide si rien n'est lisible). */
    suspend fun lire(b: Bitmap): String = runCatching { lecteur.process(InputImage.fromBitmap(b, 0)).await().text }.getOrDefault("")

    private fun dossier(ctx: Context) = File(ctx.filesDir, "textes").apply { mkdirs() }
    private fun fichier(ctx: Context, uri: Uri): File {
        val h = MessageDigest.getInstance("MD5").digest(uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dossier(ctx), "$h.txt")
    }

    /** Garde le texte d'un document enregistre (pour la recherche). */
    fun garder(ctx: Context, uri: Uri, texte: String) {
        if (texte.isNotBlank()) runCatching { fichier(ctx, uri).writeText(texte) }
    }

    fun texte(ctx: Context, uri: Uri): String = runCatching { fichier(ctx, uri).takeIf { it.exists() }?.readText() }.getOrNull() ?: ""

    /** Minuscules, sans accents : « Électricité » et « electricite » se trouvent pareil. */
    fun simple(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    // ------------------------------------------------------------------ nom propose

    private val types = listOf(
        "avis d'imposition" to "Avis d'imposition", "avis d imposition" to "Avis d'imposition", "impot sur le revenu" to "Avis d'imposition",
        "taxe fonciere" to "Taxe foncière", "bulletin de salaire" to "Bulletin de salaire", "bulletin de paie" to "Bulletin de salaire",
        "quittance de loyer" to "Quittance de loyer", "releve de compte" to "Relevé de compte", "releve d'identite bancaire" to "RIB",
        "releve d identite bancaire" to "RIB", "attestation" to "Attestation", "ordonnance" to "Ordonnance", "facture" to "Facture",
        "devis" to "Devis", "contrat" to "Contrat", "echeancier" to "Échéancier", "avis d'echeance" to "Avis d'échéance",
        "certificat" to "Certificat", "convocation" to "Convocation", "bon de commande" to "Bon de commande")

    private val emetteurs = listOf(
        "edf", "engie", "totalenergies", "enedis", "grdf", "veolia", "suez", "orange", "sosh", "sfr", "red by sfr", "free", "bouygues",
        "caf", "cpam", "ameli", "assurance maladie", "msa", "france travail", "pole emploi", "urssaf", "dgfip", "impots.gouv",
        "la poste", "la banque postale", "sncf", "credit agricole", "bnp paribas", "societe generale", "lcl", "caisse d'epargne",
        "banque populaire", "credit mutuel", "cic", "boursorama", "maif", "macif", "maaf", "matmut", "axa", "allianz", "groupama",
        "generali", "harmonie mutuelle", "mgen", "ag2r", "malakoff", "carsat", "agirc-arrco", "mairie", "prefecture", "ants")
    private val joli = mapOf("dgfip" to "Impôts", "impots.gouv" to "Impôts", "caisse d'epargne" to "Caisse d'Épargne",
        "credit agricole" to "Crédit Agricole", "societe generale" to "Société Générale", "credit mutuel" to "Crédit Mutuel",
        "la banque postale" to "La Banque Postale", "la poste" to "La Poste", "pole emploi" to "France Travail", "france travail" to "France Travail",
        "assurance maladie" to "Assurance Maladie", "ameli" to "Assurance Maladie", "bnp paribas" to "BNP Paribas", "harmonie mutuelle" to "Harmonie Mutuelle",
        "agirc-arrco" to "Agirc-Arrco", "red by sfr" to "RED by SFR", "totalenergies" to "TotalEnergies", "mairie" to "Mairie", "prefecture" to "Préfecture")

    private val moisNoms = listOf("janv", "févr", "mars", "avr", "mai", "juin", "juil", "août", "sept", "oct", "nov", "déc")
    private val moisLongs = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre")

    /**
     * Nom propose d'apres le texte de la premiere page : type + emetteur + mois et annee.
     * null si rien de reconnaissable (on garde alors « Scan du ... »).
     */
    fun nomPropose(texte: String): String? {
        if (texte.isBlank()) return null
        val t = simple(texte)
        val type = types.firstOrNull { (cle, _) -> Regex("\\b" + Regex.escape(cle) + "\\b").containsMatchIn(t) }?.second
        val emetteur = emetteurs.firstOrNull { Regex("(^|[^a-z])" + Regex.escape(it) + "([^a-z]|$)").containsMatchIn(t) }
            ?.let { joli[it] ?: if (it.length <= 4) it.uppercase() else it.replaceFirstChar { c -> c.uppercase() } }
        if (type == null && emetteur == null) return null
        return listOfNotNull(type ?: "Document", emetteur).joinToString(" ") + " – " + moisAnnee(t)
    }

    /** « nov 2026 » : la premiere date trouvee dans le texte, sinon le mois en cours. */
    private fun moisAnnee(t: String): String {
        val annee = Calendar.getInstance().get(Calendar.YEAR)
        Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})\\b").findAll(t).forEach { m ->
            val mo = m.groupValues[2].toInt()
            var a = m.groupValues[3].toInt(); if (a < 100) a += 2000
            if (mo in 1..12 && a in 1990..annee + 1) return "${moisNoms[mo - 1]} $a"
        }
        Regex("\\b(" + moisLongs.joinToString("|") + ")\\s+(\\d{4})\\b").find(t)?.let { m ->
            val a = m.groupValues[2].toInt()
            if (a in 1990..annee + 1) return "${moisNoms[moisLongs.indexOf(m.groupValues[1])]} $a"
        }
        val c = Calendar.getInstance()
        return "${moisNoms[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}"
    }
}

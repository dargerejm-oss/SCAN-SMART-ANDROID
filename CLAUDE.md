# Consignes pour Claude — SCAN SMART

> **RÈGLE N° 1 : ÉCRIRE UNIQUEMENT EN FRANÇAIS**, y compris les messages pendant le travail.

## L'appli
- Android natif : **Kotlin + Jetpack Compose** (pas de WebView). Package `com.jmdargere.scansmart`, minSdk 30.
- Scanner de documents du type CamScanner, pour des gens peu à l'aise avec la technique.
  Doit rester **très simple**, comme Clean Smart (`Documents/CLEAN_SMART`, qui sert de modèle) : bandeau bleu,
  grosses tuiles de couleur, gros boutons lisibles, peu d'options, on tutoie l'utilisateur.
- Ne publier (git push) qu'à la fin d'un lot de travail, quand l'utilisateur le demande.
- Jamais de suppression directe des fichiers de l'utilisateur. Les pages du document en cours sont des fichiers de
  travail internes (`files/doc/`) : elles ne sont oubliées que par « Nouveau document » (avec confirmation si pas enregistré).
- Code : `data/` (moteur), `AppViewModel.kt`, `ui/` (écrans).

## Version 1.0 (première version)
- Accueil (`Accueil` dans `ui/App.kt`) : bandeau orange de mise à jour, « Continuer mon document » (bleu),
  grande tuile verte « Scanner un document », « Photos de la galerie » (violet), « Taille maximale » (turquoise),
  « Mes documents » (ouvrir, ✉️ mail, 📤 partager), mode d'emploi, « Vérifier les mises à jour ».
- Scanner : ML Kit Document Scanner (`play-services-mlkit-document-scanner`, mode FULL, import galerie permis, 100 pages).
  Le module est téléchargé par les services Google la 1re fois, ensuite il marche sans Internet.
  S'il n'est pas disponible : appareil photo (`TakePicture` + FileProvider) puis détection maison.
- Détection maison (`data/Images.kt`, `Images.detecter`) : photo réduite à 320 px, seuil d'Otsu, plus grande tache claire,
  4 points extrêmes = coins. Redressement par `Matrix.setPolyToPoly` (`Images.redresser`). Utilisée pour les photos de la
  galerie et l'appareil photo de secours ; une seule photo importée ouvre directement le recadrage.
- Document en cours (`data/Document.kt`) : `files/doc/<id>.jpg` (page prête), `<id>_o.jpg` (photo d'origine, pour recadrer),
  `<id>.coins`, `ordre.txt`. Gardé si l'appli est fermée ; « déjà enregistré ? » et le nom dans les préférences `document`.
- Écran « Mon document » (`ui/Pages.kt`) : par page Monter / Baisser / Tourner / Recadrer / Retirer (« Remettre » fixé en haut),
  puis nom (« Scan du JJ-MM-AAAA à HHhMM »), PDF ou JPEG, Couleurs ou Noir et blanc, taille maximale, « Enregistrer ».
- Recadrage à la main (`ui/Recadrage.kt`) : 4 ronds jaunes à faire glisser, « Trouver » (détection), « Tout », « Valider ».
- Enregistrement (`data/Export.kt`) : PDF écrit à la main (une image JPEG /DCTDecode par page, largeur A4) → taille exacte.
  Compression : 1er essai 2200 px qualité 85 ; si trop gros, baisse de qualité puis du nombre de points (au plus 6 essais),
  cible 95 % de la limite. PDF dans `Documents/Scan Smart/`, JPEG dans `Pictures/Scan Smart/` (MediaStore, sans permission).
  Noir et blanc net : gris puis étirement entre le 4e et le 85e centième (`Images.noirEtBlanc`).
- Envoi par mail (`ui/Partage.kt`) : vise directement la fenêtre « nouveau mail » des applis qui ouvrent `mailto:` ;
  sinon partage normal.
- Réglages (`data/Reglages.kt`) : taille max (2 Mo par défaut, 0 = sans limite), PDF/JPEG, noir et blanc.
- Repris de Clean Smart : sablier `BusyDialog` + `Sablier` (temps restant lissé, avancement qui glisse), `BigButton`,
  `CatTile`, `DoneDialog` (`ui/Components.kt`), couleurs (`ui/Theme.kt`), mise à jour (`data/MiseAJour.kt`).

## Version 1.1 : trois rendus, photos papier, taille seulement à l'envoi
- Rendus (`data/Reglages.kt`, objet `Rendu`) : Document (net), Naturel (au départ, sans retouche), Photo ; curseur
  « Doux ↔ Fort » (`contraste` 0..1). `Images.rendu/document/naturel/photo`. Vignettes avec le rendu, appui long = original.
- ML Kit en `SCANNER_MODE_BASE` (sans son filtre, qui contrastait trop). Mode Photo → appareil photo + `Images.detecterPlusieurs`
  (couleur de la table prise au bord, taches, plus petit rectangle, ordre de lecture) ; source lue à 4096 px.
- Enregistrement TOUJOURS en bonne qualité ; Photo = JPEG q95 dans `Pictures/Photos numérisées/`.
  La taille choisie ne sert qu'à l'envoi : `Export.copiePourEnvoi` (copie réduite dans cache/envoi), `vm.preparerEnvoi`.
- Mode d'emploi : rubrique « Les photos papier », réglages « Document, Naturel ou Photo » et « Taille pour l'envoi ».

## Version 1.2 : carte, recherche, nom automatique, signature, « Plus… »
- Accueil : tuiles « 🪪 Carte recto-verso » (ML Kit, 2 pages max ; repli galerie 2 photos) et « 📸 Photos papier »
  (rendu Photo + appareil photo). Scanner / Galerie / Carte repartent en rendu Naturel si on était en Photo.
  `data/Carte.kt` : les 2 faces à taille réelle (85,6 × 54 mm) sur un A4 à 200 ppp.
- Texte lu sur le téléphone : `play-services-mlkit-text-recognition` (modèle fourni par les services Google, appli légère ;
  le modèle intégré `com.google.mlkit:text-recognition` faisait passer l'APK de 4 à 23 Mo). `data/Texte.kt` :
  `nomPropose` (type + émetteur + mois), texte gardé dans `files/textes/<md5 uri>.txt`, recherche sans accents (`vm.rechercher`).
  Nom proposé tant que l'utilisateur n'a pas tapé le sien (`vm.changerNom`, `nomChoisi`).
- Signature (`ui/Signature.kt`) : dessin du doigt → `files/signature.png` (fond transparent), placement glisser + taille,
  `Document.signer` (la photo d'origine n'est pas touchée : recadrer/tourner enlève la signature).
- « Plus… » sous Mes documents (`ui/Plus.kt`) : 🔒 copie protégée (`data/Chiffrement.kt`, norme PDF Standard V4/R4 AES-128,
  vérifiée avec PyMuPDF) et 📎 assembler (`Export.assembler`, relit les JPEG de nos PDF). « 💬 Un souci ? » en bas de l'accueil.
- `ndk.abiFilters` ARM seulement ; `-Pemulateur` ajoute x86_64 pour l'émulateur.

## Version 1.3 : essai de 30 jours (comme Clean Smart)
- Flavors `complet` (SCAN_SMART.apk) et `essai` (SCAN_SMART_TEST_30_JOURS.apk, `BuildConfig.ESSAI_JOURS` = 30), même identifiant.
  `data/Essai.kt` (compte à rebours depuis le 1er lancement), ligne « 🎁 Version d'essai » sur l'accueil, écran `EssaiTermine` (`ui/Plus.kt`).
  La mise à jour de l'essai télécharge l'APK d'essai (`MiseAJour.lienApk`). La page de présentation ne propose que l'essai.
- Construire : `gradle assembleCompletRelease assembleEssaiRelease`.

## Version 1.4 : corbeille dans « Mes documents »
- Bouton 🗑️ sur chaque document (`vm.mettreCorbeille`). Images : `MediaStore.createTrashRequest` (confirmation d'Android).
  PDF : Android refuse la demande (« pas un média ») ; l'appli, propriétaire du fichier, met elle-même `IS_TRASHED = 1`
  après sa propre confirmation. Dans les deux cas : corbeille d'Android, récupérable 30 jours, jamais d'effacement direct.

## Version 1.5 : bouton Scanner, contacts habituels, dossiers, rappels
- Raccourci : statique `res/xml/raccourcis.xml` (appui long sur l'icône) + épinglé (`poserRaccourci` dans `ui/Envoi.kt`,
  ligne « 📌 » sur l'accueil tant que `vm.raccourciPose` est faux). Action `MainActivity.ACTION_SCANNER` → `vm.demandeScan`.
- Contacts habituels (`data/Habituels.kt`, préférences « habituels ») : « Envoyer par mail » ouvre `ChoixDestinataire`
  si la liste n'est pas vide ; l'adresse part dans `EXTRA_EMAIL` (`Partage.envoyerMail(..., a)`). Gérés dans les réglages.
- Dossiers automatiques (`Texte.dossier`, `DOSSIERS`, `EMOJI`) : gardés dans des fichiers `.dossier` à côté des textes ;
  puces de filtre sous la recherche (`Puce`). Photos papier → « Photos ».
- Date limite (`Texte.echeance` : mot déclencheur puis date à moins de 60 caractères, dans le futur, moins de 18 mois) →
  `CarteEcheance` dans le résultat → `data/Rappels.kt` : AlarmManager `setWindow` la veille à 10 h, relancé au démarrage
  (`RECEIVE_BOOT_COMPLETED`), notification « rappels » (permission POST_NOTIFICATIONS demandée à ce moment-là).

## Version 1.6 : WhatsApp, aide « ? », À propos, Nouveautés, présentation
- WhatsApp direct : bouton vert dans la fenêtre « C'est enregistré » et 💬 sur chaque document (`vm.preparerEnvoi(..., whatsapp = true)`,
  `Partage.whatsapp` : essaie `com.whatsapp` puis `com.whatsapp.w4b`, sinon toutes les applis). La copie est réduite à la taille choisie.
- Petit « ? » dans le bandeau bleu de chaque écran (sauf le mode d'emploi) : `AideDialog`, `texteAide(ecran)` (`ui/Aide.kt`).
- « ℹ️ À propos · présentation » en bas de l'accueil (`AProposDialog` : version, auteur, WhatsApp, e-mail, Instagram, revoir la présentation).
- Présentation animée `assets/presentation.gif` (copie dans `store/promo/`) lue par `ImageDecoder` / `AnimatedImageDrawable` (pas de bibliothèque).
  Lancée seulement au tout premier démarrage (pref `accueil.presentation_vue`), rejouable depuis « À propos ».
- « Quoi de neuf » : `store/nouveautes.json` (`fr`) est mis dans `version.json` par le workflow (jq) ; `MiseAJour.notes` ; texte au-dessus du bandeau orange.
  Fiche « Nouveautés » (`NouveautesDialog`) une seule fois après une mise à jour (pref `accueil.nouveautes` = dernier versionCode vu ;
  jamais sur une installation neuve : `lastUpdateTime - firstInstallTime`). Pour la prochaine version : changer ce texte ET `NouveautesDialog`.
- Workflow : les branches `claude/**` publient une préversion `test-N` (jamais proposée par la mise à jour) ; seul `main` publie `apk-N` (dernière version).
- Non compilé en local : vérifier le build GitHub, puis sur un téléphone.

## Mise à jour depuis l'appli
- Le workflow publie `version.json` avec l'APK ; l'appli le lit à chaque retour (au plus toutes les 10 min).
- Bandeau orange sur l'accueil → téléchargement + installation par PackageInstaller (`REQUEST_INSTALL_PACKAGES`,
  `MiseAJour.Recepteur`) ; repli sur le navigateur si ça échoue.

## Mode d'emploi
- PDF intégré `app/src/main/assets/manuel_fr.pdf`, affiché dans l'appli (`ui/Manual.kt`).
- Pour le modifier : éditer `store/manuel/make_manual.py` puis `python store/manuel/make_manual.py` (reportlab + pillow).
  Pas d'emoji au milieu d'une étape (reportlab les dessine en carrés).

## Construire et tester en local
- `JAVA_HOME` = `C:/Program Files/Android/Android Studio/jbr`, `ANDROID_HOME` = `%LOCALAPPDATA%/Android/Sdk`,
  Gradle 9.6.0 de `~/.gradle/wrapper/dists` (`gradle assembleRelease`).
- Clé de test jetable (`KEYSTORE_FILE` / `KEYSTORE_PASSWORD`, alias `scansmart`) pour l'émulateur seulement ; il faut alors
  désinstaller l'appli avant d'installer la vraie version (signature différente).
- Émulateur : AVD `Medium_Phone_API_37.0`, `adb -s emulator-5554`. Tester l'APK « release » : la version debug est très
  lente sur l'émulateur (faux gels « ne répond pas »). Dans Bash : `MSYS_NO_PATHCONV=1` pour les chemins `/sdcard`.
- Sur l'émulateur, le bouton galerie du scanner de Google permet de lui donner une photo de document.

## Publication
- GitHub construit l'APK signé à chaque envoi sur `main` (`.github/workflows/build.yml`).
- Clé de signature privée dans les secrets GitHub `KEYSTORE_B64` et `KEYSTORE_PASSWORD` (jamais dans le dépôt).
  Copie de la clé hors du dépôt : `Documents/SCAN_SMART_CLE/` (à garder précieusement : sans elle, plus de mise à jour).
- Augmenter `versionCode` et `versionName` dans `app/build.gradle` à chaque nouvelle version.
- Lien : https://github.com/dargerejm-oss/SCAN-SMART-ANDROID/releases/latest/download/SCAN_SMART.apk

## Style des réponses
- Expliquer simplement, sans jargon ; l'utilisateur teste sur son téléphone Android.

"""
Fabrique le mode d'emploi illustre de Scan Smart (en francais) :
    app/src/main/assets/manuel_fr.pdf

Usage :  python store/manuel/make_manual.py      (depuis le dossier SCAN_SMART, sous Windows)
Besoin : pip install reportlab pillow
         polices Windows : Segoe UI (texte) et Segoe UI Emoji (icones en couleur)
Repris de Clean Smart. Pas d'emoji au milieu d'une etape (reportlab les dessine en carres).
"""
import os
import tempfile

from PIL import Image, ImageDraw, ImageFont
from reportlab.lib.colors import HexColor, white
from reportlab.lib.pagesizes import A5
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.pdfgen import canvas

FONTS = r"C:\Windows\Fonts"
pdfmetrics.registerFont(TTFont("UI", os.path.join(FONTS, "segoeui.ttf")))
pdfmetrics.registerFont(TTFont("UIB", os.path.join(FONTS, "segoeuib.ttf")))
pdfmetrics.registerFont(TTFont("UISB", os.path.join(FONTS, "seguisb.ttf")))
EMOJI_FONT = os.path.join(FONTS, "seguiemj.ttf")

W, H = A5                      # 420 x 595 points
M = 30                         # marge
VIOLET = HexColor("#0D47A1")
NUIT = HexColor("#0F0F1E")
ENCRE = HexColor("#1E1E2E")
GRIS = HexColor("#6B6B80")
FOND = HexColor("#F6F5FF")
VERT_TXT = HexColor("#1F7A4D")
COUL = {
    "vert": HexColor("#2E7D32"), "turquoise": HexColor("#00838F"), "bleu": HexColor("#1E4FB4"), "rouge": HexColor("#C62828"),
    "violet": HexColor("#6A1B9A"), "orange": HexColor("#EF6C00"), "indigo": HexColor("#5B4BE0"),
}

# ---------------------------------------------------------------- icones (emoji en couleur)

_EMOJI_DIR = tempfile.mkdtemp(prefix="ss_emoji_")
_EMOJI_CACHE = {}


def emoji_png(e):
    """Dessine un emoji en couleur (Segoe UI Emoji) et renvoie le chemin d'une image PNG carree."""
    if e in _EMOJI_CACHE:
        return _EMOJI_CACHE[e]
    font = ImageFont.truetype(EMOJI_FONT, 109)
    img = Image.new("RGBA", (300, 200), (0, 0, 0, 0))
    ImageDraw.Draw(img).text((20, 20), e, font=font, embedded_color=True)
    box = img.getbbox() or (0, 0, 1, 1)
    img = img.crop(box)
    side = max(img.size)
    sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    sq.paste(img, ((side - img.width) // 2, (side - img.height) // 2), img)
    path = os.path.join(_EMOJI_DIR, f"e{len(_EMOJI_CACHE)}.png")
    sq.save(path)
    _EMOJI_CACHE[e] = path
    return path


def icon(c, e, x, y, size):
    c.drawImage(emoji_png(e), x, y, size, size, mask="auto")


def icon_round(c, e, cx, cy, r, bg=white):
    c.setFillColor(bg)
    c.circle(cx, cy, r, stroke=0, fill=1)
    s = r * 1.25
    icon(c, e, cx - s / 2, cy - s / 2, s)


# ---------------------------------------------------------------- texte

def fr_spaces(text):
    """Espaces insecables avant « » ? ! : » et apres « (typographie francaise : pas de signe seul en debut de ligne)."""
    for a, b in ((" »", " »"), ("« ", "« "), (" ?", " ?"), (" !", " !"), (" :", " :")):
        text = text.replace(a, b)
    return text


def wrap(c, text, font, size, width):
    lines = []
    for para in fr_spaces(text).split("\n"):
        cur = ""
        for w in [x for x in para.split(" ") if x]:
            t = (cur + " " + w).strip()
            if c.stringWidth(t, font, size) <= width:
                cur = t
            else:
                if cur:
                    lines.append(cur)
                cur = w
        lines.append(cur)
    return lines


def text_block(c, text, x, y, width, font="UI", size=16.5, color=ENCRE, lead=1.32):
    """Ecrit un paragraphe et renvoie la nouvelle position y (sous le texte)."""
    c.setFillColor(color)
    c.setFont(font, size)
    for line in wrap(c, text, font, size, width):
        c.drawString(x, y - size, line)
        y -= size * lead
    return y


# ---------------------------------------------------------------- mise en page

class Doc:
    def __init__(self, path, t):
        self.c = canvas.Canvas(path, pagesize=A5)
        self.c.setTitle(f"Scan Smart - {t['subtitle']}")
        self.c.setAuthor("JM Dargère")
        self.t = t
        self.page = 0
        self.y = 0

    def new_page(self, header=True):
        if self.page:
            self.footer()
            self.c.showPage()
        self.page += 1
        c = self.c
        c.setFillColor(white)
        c.rect(0, 0, W, H, stroke=0, fill=1)
        if header:
            c.setFillColor(VIOLET)
            c.rect(0, H - 46, W, 46, stroke=0, fill=1)
            icon(c, "📄", M - 4, H - 37, 26)
            c.setFillColor(white)
            c.setFont("UIB", 20)
            c.drawString(M + 28, H - 31, "SCAN SMART")
            self.y = H - 66
        else:
            self.y = H - M

    def footer(self):
        if self.page <= 1:
            return
        c = self.c
        c.setFillColor(GRIS)
        c.setFont("UI", 8.5)
        c.drawString(M, 16, self.t["footer"])
        c.drawRightString(W - M, 16, str(self.page))

    def need(self, h):
        if self.y - h < 40:
            self.new_page()

    def banner(self, e, title, color):
        """Grand bandeau de couleur avec icone : le titre de la page."""
        c = self.c
        lines = wrap(c, title.upper(), "UIB", 17, W - 2 * M - 80)
        h = max(52, 22 + len(lines) * 21)
        self.need(h + 10)
        c.setFillColor(COUL[color])
        c.roundRect(M, self.y - h, W - 2 * M, h, 14, stroke=0, fill=1)
        icon(c, e, M + 14, self.y - h / 2 - 17, 34)
        c.setFillColor(white)
        c.setFont("UIB", 17)
        ty = self.y - (h - len(lines) * 21) / 2 - 16
        for ln in lines:
            c.drawCentredString(W / 2 + 22, ty, ln)
            ty -= 21
        self.y -= h + 16

    def para(self, text, size=16.5, color=ENCRE, font="UI"):
        lines = wrap(self.c, text, font, size, W - 2 * M)
        self.need(len(lines) * size * 1.32 + 6)
        self.y = text_block(self.c, text, M, self.y, W - 2 * M, font, size, color) - 8

    def step(self, n, text, color):
        """Etape numerotee : rond de couleur + texte en gros."""
        c = self.c
        size = 16.5
        lines = wrap(c, text, "UI", size, W - 2 * M - 40)
        h = len(lines) * size * 1.32
        self.need(h + 12)
        c.setFillColor(COUL[color])
        c.circle(M + 14, self.y - 14, 14, stroke=0, fill=1)
        c.setFillColor(white)
        c.setFont("UIB", 14)
        c.drawCentredString(M + 14, self.y - 19, str(n))
        self.y = text_block(c, text, M + 40, self.y - 2, W - 2 * M - 40, "UI", size) - 12

    def item(self, e, title, text):
        """Ligne avec icone : un titre en gras et une explication."""
        c = self.c
        tl = wrap(c, title, "UIB", 16, W - 2 * M - 44)
        bl = wrap(c, text, "UI", 15, W - 2 * M - 44)
        h = len(tl) * 21 + len(bl) * 19.5 + 8
        self.need(h + 6)
        icon_round(c, e, M + 15, self.y - 15, 15, FOND)
        y = text_block(c, title, M + 42, self.y, W - 2 * M - 44, "UIB", 16, lead=1.3)
        y = text_block(c, text, M + 42, y, W - 2 * M - 44, "UI", 15, GRIS, lead=1.3)
        self.y = y - 10

    def option(self, e, title, text, know):
        """Annexe des options : bandeau bleu + explication + « A savoir »."""
        c = self.c
        bl = wrap(c, text, "UI", 14.5, W - 2 * M - 8)
        kl = wrap(c, know, "UI", 14, W - 2 * M - 8)
        self.need(34 + len(bl) * 19 + len(kl) * 18.5 + 14)
        c.setFillColor(COUL["bleu"])
        c.roundRect(M, self.y - 28, W - 2 * M, 28, 9, stroke=0, fill=1)
        icon(c, e, M + 8, self.y - 23, 18)
        c.setFillColor(white)
        c.setFont("UIB", 14.5)
        c.drawString(M + 34, self.y - 19.5, title)
        y = text_block(c, text, M + 4, self.y - 34, W - 2 * M - 8, "UI", 14.5, lead=1.3)
        y = text_block(c, know, M + 4, y, W - 2 * M - 8, "UI", 14, VERT_TXT, lead=1.3)
        self.y = y - 12

    def card(self, e, title, text, color):
        """Carte de couleur de la page « Comment ca marche ? »."""
        c = self.c
        tl = wrap(c, title, "UIB", 16.5, W - 2 * M - 78)
        bl = wrap(c, text, "UI", 14.5, W - 2 * M - 78)
        h = max(70, 18 + len(tl) * 21 + len(bl) * 19.2)
        self.need(h + 8)
        c.setFillColor(COUL[color])
        c.roundRect(M, self.y - h, W - 2 * M, h, 14, stroke=0, fill=1)
        icon_round(c, e, M + 32, self.y - h / 2, 22)
        y = text_block(c, title, M + 64, self.y - 8, W - 2 * M - 78, "UIB", 16.5, white, 1.27)
        text_block(c, text, M + 64, y, W - 2 * M - 78, "UI", 14.5, white, 1.32)
        self.y -= h + 9

    def save(self):
        self.footer()
        self.c.save()


def phone(c, x, y, w, h):
    """Petit dessin du telephone avec l'ecran d'accueil de Scan Smart."""
    c.setFillColor(HexColor("#2B2B3A"))
    c.roundRect(x, y, w, h, 16, stroke=0, fill=1)
    sx, sy, sw, sh = x + 6, y + 6, w - 12, h - 12
    c.setFillColor(HexColor("#F4F6FB"))
    c.roundRect(sx, sy, sw, sh, 12, stroke=0, fill=1)
    c.setFillColor(HexColor("#0D47A1"))
    c.roundRect(sx, sy + sh - 24, sw, 24, 12, stroke=0, fill=1)
    c.rect(sx, sy + sh - 24, sw, 12, stroke=0, fill=1)
    c.setFillColor(white)
    c.setFont("UIB", 8.5)
    c.drawCentredString(sx + sw / 2, sy + sh - 16, "SCAN SMART")
    # grande tuile verte « Scanner un document »
    c.setFillColor(HexColor("#2E7D32")); c.roundRect(sx + 6, sy + sh - 92, sw - 12, 60, 8, stroke=0, fill=1)
    icon(c, "📷", sx + 12, sy + sh - 56, 16)
    c.setFillColor(white); c.roundRect(sx + 12, sy + sh - 78, sw - 40, 5, 2.5, stroke=0, fill=1)
    c.roundRect(sx + 12, sy + sh - 86, sw - 60, 4, 2, stroke=0, fill=1)
    # deux tuiles : galerie (violet) et taille (turquoise)
    tw = (sw - 18) / 2
    c.setFillColor(HexColor("#6A1B9A")); c.roundRect(sx + 6, sy + sh - 140, tw, 42, 7, stroke=0, fill=1)
    icon(c, "🖼️", sx + 11, sy + sh - 116, 13)
    c.setFillColor(HexColor("#00838F")); c.roundRect(sx + 12 + tw, sy + sh - 140, tw, 42, 7, stroke=0, fill=1)
    icon(c, "⚙️", sx + 17 + tw, sy + sh - 116, 13)
    # liste des documents
    for k in range(3):
        yy = sy + sh - 170 - k * 26
        if yy < sy + 6:
            break
        c.setFillColor(white); c.roundRect(sx + 6, yy, sw - 12, 22, 6, stroke=0, fill=1)
        icon(c, "📄", sx + 10, yy + 4, 13)
        c.setFillColor(HexColor("#B0B6C8")); c.roundRect(sx + 28, yy + 9, sw - 64, 5, 2.5, stroke=0, fill=1)
        c.setFillColor(HexColor("#1565C0")); c.roundRect(sx + sw - 30, yy + 3, 18, 16, 4, stroke=0, fill=1)


TEXTS = {
    "fr": {
        "subtitle": "Mode d'emploi",
        "tag": "Tes papiers en PDF, bien droits,\nprêts à partir par mail.",
        "credit": "Créé par JM Dargère",
        "footer": "SCAN SMART — Créé par JM Dargère",
        "how_title": "Comment ça marche ?",
        "how": [
            ("📷", "vert", "1. Scanner", "Pose la feuille à plat sur une table et touche la grande tuile verte. L'appli trouve les bords toute seule."),
            ("📑", "bleu", "2. Plusieurs pages", "Prends toutes les pages à la suite : elles vont toutes dans le même document."),
            ("💾", "violet", "3. Enregistrer", "Un seul bouton : un PDF (ou des images JPEG), réduit pour passer par mail."),
            ("✉️", "orange", "4. Envoyer", "Touche « Envoyer par mail » : le document est déjà joint au mail."),
        ],
        "sections": [
            ("🏠", "bleu", "L'accueil",
             "Tout est sur un seul écran :",
             [("item", "📷", "Scanner un document", "La grande tuile verte. Elle ouvre l'appareil photo du scanner."),
              ("item", "🖼️", "Photos de la galerie", "Pour transformer des photos déjà prises en document."),
              ("item", "🪪", "Carte recto-verso", "Carte d'identité, Vitale, permis : les deux faces sur une seule page A4, à taille réelle."),
              ("item", "📸", "Photos papier", "Tes vieux tirages, plusieurs à la fois, rangés dans la galerie."),
              ("item", "⚙️", "Réglages d'envoi", "La taille de la copie envoyée (2 Mo par défaut, passe par tous les mails) et tes contacts habituels."),
              ("item", "📂", "Mes documents", "Les derniers documents. Touche pour ouvrir, l'enveloppe pour envoyer par mail, la corbeille pour le jeter (récupérable 30 jours). Tape un mot dans la recherche (EDF, mutuelle...) pour retrouver un document. Les petits boutons (Maison, Santé, Factures...) montrent un seul dossier : l'appli range chaque document toute seule."),
              ("item", "📌", "Bouton Scanner", "Touche « Mettre un bouton Scanner » : un bouton arrive sur l'écran du téléphone et ouvre directement le scanner."),
              ("item", "💬", "Un souci ?", "En bas de l'accueil : ton message est déjà prêt, avec le nom de l'appli et ton téléphone."),
              ("item", "🆕", "Bandeau orange", "Une nouvelle version existe : touche-le, elle s'installe toute seule.")]),
            ("📷", "vert", "Scanner une feuille",
             "Le scanner de Google trouve les bords et redresse la page, même prise de travers.",
             [("step", "Pose la feuille à plat, sur une table plutôt foncée, avec une bonne lumière."),
              ("step", "Tiens le téléphone au-dessus de la feuille. La photo se prend toute seule quand le cadre est bon (ou touche le gros rond blanc)."),
              ("step", "Pour la page suivante, recommence : toutes les pages vont dans le même document."),
              ("step", "Si un coin est mal placé, touche « Recadrer et faire pivoter » pour déplacer les coins."),
              ("step", "Touche le bouton bleu en bas à droite (« Suivant ») : les pages arrivent dans « Mon document ».")]),
            ("📑", "violet", "Mon document",
             "Chaque page a ses boutons :",
             [("item", "⬆️", "Monter / Baisser", "Pour remettre les pages dans le bon ordre."),
              ("item", "🔄", "Tourner", "Un quart de tour, si la page est couchée."),
              ("item", "✂️", "Recadrer", "Fais glisser les 4 ronds jaunes sur les coins de la feuille, puis « Valider »."),
              ("item", "✍️", "Signer", "Signe du doigt, puis fais glisser la signature à sa place. Elle est gardée pour la prochaine fois."),
              ("item", "🗑️", "Retirer", "La page quitte le document. « Remettre » la fait revenir tout de suite."),
              ("item", "➕", "Scanner / Galerie", "Pour ajouter d'autres pages à la fin.")]),
            ("💾", "turquoise", "Enregistrer et envoyer",
             "En bas de « Mon document » :",
             [("step", "Le nom est proposé tout seul d'après le papier (par exemple Facture EDF – nov 2026). Tu peux le changer."),
              ("step", "Choisis PDF (un seul fichier, conseillé) ou JPEG (une image par page)."),
              ("step", "En haut, choisis le rendu : Document (texte net), Naturel (sans retouche) ou Photo (photos papier)."),
              ("step", "Touche le gros bouton vert « Enregistrer ». Le sablier montre le temps restant."),
              ("step", "Ensuite : Envoyer par mail, Partager (WhatsApp, Drive...), Ouvrir, ou Nouveau document. La copie envoyée est réduite toute seule ; ta version reste en bonne qualité."),
              ("step", "Si l'appli voit une date limite (« à payer avant le... »), touche « Me le rappeler la veille » : le téléphone te prévient la veille à 10 h.")]),
            ("✉️", "violet", "Envoyer en un geste",
             "Pour ceux à qui tu envoies souvent (mutuelle, comptable, notaire...) :",
             [("step", "Dans Réglages d'envoi, touche « Ajouter un contact » : un nom (Mutuelle) et son adresse mail."),
              ("step", "Ensuite, « Envoyer par mail » te propose ce contact en gros bouton."),
              ("step", "Touche-le : le mail s'ouvre avec l'adresse déjà remplie et le document déjà joint. Il ne reste qu'à envoyer."),
              ("step", "Pour quelqu'un d'autre, touche « Autre adresse ».")]),
            ("🖼️", "orange", "Les photos papier",
             "Pour numériser tes vieux tirages, plusieurs à la fois :",
             [("step", "Dans « Mon document », touche le rendu Photo."),
              ("step", "Pose plusieurs photos sur une table foncée, sans flash, près d'une fenêtre (pas de reflets)."),
              ("step", "Touche Scanner (ou Galerie) : chaque photo est trouvée, découpée et redressée à part."),
              ("step", "Touche « Enregistrer les photos » : elles arrivent dans la galerie, album Photos numérisées, en haute qualité.")]),
        ],
        "options_title": "Les réglages expliqués",
        # (la rubrique « Pour aller plus loin » est dans les options ci-dessous)
        "options": [
            ("📏", "Taille pour l'envoi", "Quand tu envoies, une copie est réduite à cette taille : 1, 2, 5 ou 10 Mo, une autre valeur, ou sans limite.",
             "À savoir : 2 Mo passe partout. Ta version gardée sur le téléphone n'est jamais réduite."),
            ("📄", "PDF ou JPEG", "PDF : toutes les pages dans un seul fichier. JPEG : une image par page, visible aussi dans la galerie.",
             "À savoir : pour une administration ou une banque, choisis PDF."),
            ("🎨", "Document, Naturel ou Photo", "Document : papier bien blanc, écriture bien noire. Naturel : les vraies couleurs, sans retouche. Photo : pour les photos papier.",
             "À savoir : garde le doigt sur une page pour voir l'original. Le curseur Doux / Fort règle le contraste."),
            ("🔒", "Pour aller plus loin : mot de passe", "Sous Mes documents, touche « Plus... » puis Protéger : une copie du PDF demande un mot de passe à l'ouverture.",
             "À savoir : donne le mot de passe par téléphone, pas dans le même mail. L'appli ne le garde pas."),
            ("📎", "Pour aller plus loin : assembler", "« Plus... » puis Assembler : touche les documents dans l'ordre voulu, ils forment un seul PDF.",
             "À savoir : les originaux ne sont pas touchés."),
            ("🗂️", "Où sont mes fichiers ?", "Les PDF vont dans Documents › Scan Smart, les JPEG dans Images › Scan Smart, les photos papier dans Images › Photos numérisées.",
             "À savoir : l'appli « Fichiers » du téléphone les montre aussi."),
        ],
        "faq_title": "Questions fréquentes",
        "faq": [
            ("Faut-il Internet ?", "Non pour scanner. La toute première fois, le téléphone peut télécharger le scanner de Google (quelques secondes)."),
            ("Le scanner ne s'ouvre pas ?", "Scan Smart prend alors une photo normale et trouve les bords lui-même. Vérifie ensuite avec « Recadrer »."),
            ("Mon document est-il envoyé quelque part ?", "Non. Tout reste sur le téléphone, jusqu'à ce que tu l'envoies toi-même."),
            ("J'ai fermé l'appli avant d'enregistrer ?", "Pas de souci : tes pages sont gardées. Touche « Continuer mon document »."),
            ("Comment avoir la dernière version ?", "Un bandeau orange apparaît sur l'accueil : touche-le. Ou touche « Vérifier les mises à jour » en bas de l'accueil."),
        ],
        "contact": "Une question ? Écris-moi : dargerejm@gmail.com — Instagram @jean_michel_dargere",
    },
}


def build(lang, path):
    t = TEXTS[lang]
    d = Doc(path, t)
    c = d.c

    # ---- couverture
    d.new_page(header=False)
    c.setFillColor(HexColor("#0B1F44"))
    c.rect(0, 0, W, H, stroke=0, fill=1)
    c.setFillColor(VIOLET)
    c.roundRect(W / 2 - 50, H - 200, 100, 100, 26, stroke=0, fill=1)
    icon(c, "📄", W / 2 - 36, H - 186, 72)
    c.setFillColor(white)
    c.setFont("UIB", 38)
    c.drawCentredString(W / 2, H - 252, "SCAN SMART")
    c.setFillColor(HexColor("#90CAF9"))
    c.setFont("UI", 19)
    c.drawCentredString(W / 2, H - 280, t["subtitle"])
    c.setFillColor(white)
    c.setFont("UI", 15)
    y = H - 320
    for ln in t["tag"].split("\n"):
        c.drawCentredString(W / 2, y, ln)
        y -= 21
    for i, e in enumerate(["📷", "📑", "✂️", "💾", "✉️"]):
        icon(c, e, W / 2 - 130 + i * 56, 120, 40)
    c.setFillColor(HexColor("#A3B5D7"))
    c.setFont("UI", 10)
    c.drawCentredString(W / 2, 40, t["credit"])

    # ---- comment ca marche
    d.new_page()
    c.setFillColor(ENCRE)
    c.setFont("UIB", 22)
    c.drawString(M, d.y - 20, t["how_title"])
    d.y -= 38
    for e, col, title, text in t["how"]:
        d.card(e, title, text, col)

    # ---- une page par partie (avec le dessin du telephone sur la premiere)
    for i, (e, col, title, intro, parts) in enumerate(t["sections"]):
        d.new_page()
        d.banner(e, title, col)
        if intro:
            d.para(intro)
        n = 0
        for p in parts:
            if p[0] == "step":
                n += 1
                d.step(n, p[1], col)
            else:
                d.item(p[1], p[2], p[3])
        if i == 0 and d.y > 230:
            phone(c, W / 2 - 65, 50, 130, d.y - 80 if d.y - 80 < 250 else 250)

    # ---- reglages
    d.new_page()
    c.setFillColor(ENCRE)
    c.setFont("UIB", 22)
    c.drawString(M, d.y - 20, t["options_title"])
    d.y -= 38
    for e, title, text, know in t["options"]:
        d.option(e, title, text, know)

    # ---- questions frequentes
    d.new_page()
    c.setFillColor(ENCRE)
    c.setFont("UIB", 22)
    c.drawString(M, d.y - 20, t["faq_title"])
    d.y -= 40
    for q, a in t["faq"]:
        lines = wrap(c, q, "UIB", 17.5, W - 2 * M)
        d.need(len(lines) * 23 + 64)
        d.y = text_block(c, q, M, d.y, W - 2 * M, "UIB", 17.5, COUL["orange"], 1.28) - 2
        d.y = text_block(c, a, M, d.y, W - 2 * M, "UI", 15.5, ENCRE, 1.32) - 16
    contact = t["contact"]
    lignes = wrap(c, contact, "UI", 15, W - 2 * M - 32)
    h = 26 + len(lignes) * 20.5
    d.need(h + 10)
    c.setFillColor(COUL["vert"])
    c.roundRect(M, d.y - h, W - 2 * M, h, 14, stroke=0, fill=1)
    text_block(c, contact, M + 16, d.y - 12, W - 2 * M - 32, "UI", 15, white, 1.35)
    d.y -= h + 10
    d.save()


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    assets = os.path.normpath(os.path.join(here, "..", "..", "app", "src", "main", "assets"))
    os.makedirs(assets, exist_ok=True)
    out = os.path.join(assets, "manuel_fr.pdf")
    build("fr", out)
    print("OK", out)

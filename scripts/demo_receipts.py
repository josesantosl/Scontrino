#!/usr/bin/env python3
"""Fake Liggl receipts, one per store locale, for the scanner screenshots.

Made for an A4-wide (210 mm) thermal roll: one PDF page per receipt, the 80 mm
receipt lying sideways to save paper. Print at 100 %, cut along the dashed
lines. The small grey label next to each receipt says which locale it is for.

Same products everywhere (names that read the same in every language); each
country gets its own layout, VAT rates, tax id, date format and payment lines.
Totals and VAT tables are computed here. Everything is invented: tax ids have
wrong check digits on purpose, so they cannot belong to a real company.

Usage: scripts/demo_receipts.py
Output: scripts/demo_receipts/<locale>.svg (upright, for previews) and
        scripts/demo_receipts.pdf (for printing). Needs rsvg-convert.
"""
import subprocess
from pathlib import Path
from xml.sax.saxutils import escape

HERE = Path(__file__).resolve().parent
OUT_DIR = HERE / "demo_receipts"
PDF = HERE / "demo_receipts.pdf"

W = 80.0                 # receipt width (mm)
MARGIN = 4.0             # left/right margin inside the receipt
FS = 3.3                 # body font size (mm)
BIG = 4.4                # font size of the total line
CHAR = 0.602             # DejaVu Sans Mono advance, in em
LINE = 1.45              # line height, in font sizes
PAGE_W, PAGE_H = 210.0, W + 10.0
MAX_LEN = PAGE_W - 10.0  # the receipt must fit across the roll


def chars(size):
    return int((W - 2 * MARGIN) / (CHAR * size))


COLS = chars(FS)         # 36 characters per body line
BIG_COLS = chars(BIG)    # 27 characters per total line

# name, unit price in cents, tax class
PRODUCTS = [
    ("MOZZARELLA 125G", 89, "basic"),
    ("SPAGHETTI 500G", 109, "basic"),
    ("PESTO 190G", 259, "food"),
    ("PARMIGIANO REGGIANO", 439, "basic"),
    ("PROSCIUTTO CRUDO", 299, "food"),
    ("GNOCCHI 500G", 129, "basic"),
    ("ESPRESSO 250G", 349, "coffee"),
    ("GRISSINI 250G", 159, "food"),
    ("TIRAMISU 2X90G", 299, "food"),
    ("COLA 1,5L", 95, "drink"),
    ("HUMMUS 200G", 199, "food"),
    ("PIZZA MARGHERITA", 249, "food"),
]
QUANTITY = {"COLA 1,5L": 2}
DISCOUNT = {"ESPRESSO 250G": (20, 70)}   # percent, cents


class Item:
    def __init__(self, name, unit, cls, qty=1, discount=0, weight=None):
        self.name, self.unit, self.cls = name, unit, cls
        self.qty, self.discount, self.weight = qty, discount, weight

    @property
    def gross(self):
        return self.unit * self.qty if self.weight is None else round(self.unit * self.weight)

    @property
    def paid(self):
        return self.gross - self.discount


def items(dot_decimals=False, discounts=True):
    out = []
    for name, unit, cls in PRODUCTS:
        if dot_decimals:
            name = name.replace("1,5L", "1.5L")
        disc = DISCOUNT.get(name, (0, 0))[1] if discounts else 0
        out.append(Item(name, unit, cls, QUANTITY.get(name.replace("1.5L", "1,5L"), 1), disc))
    return out


def money(cents, dec=","):
    sign = "-" if cents < 0 else ""
    cents = abs(cents)
    return f"{sign}{cents // 100}{dec}{cents % 100:02d}"


def rate_str(rate, dec=","):
    return (f"{rate:g}").replace(".", dec) + "%"


def vat_table(item_list, rates):
    """[(rate, net, vat, gross)] with VAT included in the prices."""
    by_rate = {}
    for it in item_list:
        r = rates[it.cls]
        by_rate[r] = by_rate.get(r, 0) + it.paid
    table = []
    for r in sorted(by_rate):
        gross = by_rate[r]
        vat = round(gross * r / (100 + r))
        table.append((r, gross - vat, vat, gross))
    return table


class Receipt:
    def __init__(self, locale):
        self.locale = locale
        self.lines = []

    def c(self, text, bold=False, size=FS):
        assert len(text) <= chars(size), f"{self.locale}: too long: {text!r}"
        self.lines.append(("c", text, bold, size))

    def row(self, left, *cols, bold=False, size=FS):
        """left-aligned text plus right-aligned (text, end column) cells."""
        width = chars(size)
        buf = list(left.ljust(width))
        used = len(left.rstrip())
        for text, end in cols:
            start = end - len(text)
            assert start > used and end <= width, f"{self.locale}: overlap in {left!r} {cols!r}"
            buf[start:end] = text
            used = end
        self.lines.append(("l", "".join(buf).rstrip(), bold, size))

    def rule(self):
        self.lines.append(("l", "-" * COLS, False, FS))

    def gap(self, mm=2.5):
        self.lines.append(("gap", mm, False, FS))

    def body(self):
        """SVG elements in receipt coordinates (mm) and the receipt length."""
        y, els = 3.0, []
        for kind, text, bold, size in self.lines:
            if kind == "gap":
                y += text
                continue
            y += size * LINE
            x, anchor = (W / 2, "middle") if kind == "c" else (MARGIN, "start")
            weight = ' font-weight="bold"' if bold else ""
            els.append(
                f'<text x="{x:.2f}" y="{y:.2f}" font-size="{size}" text-anchor="{anchor}"{weight}>'
                f"{escape(text)}</text>"
            )
        length = y + 7.0
        assert length <= MAX_LEN, f"{self.locale}: {length:.0f} mm does not fit across the roll"
        return "\n".join(els), length


STYLE = (
    "<style>text { font-family: 'DejaVu Sans Mono', monospace; fill: #111; "
    "white-space: pre; }</style>"
)


def upright_svg(r):
    body, length = r.body()
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}mm" height="{length:.1f}mm" '
        f'viewBox="0 0 {W} {length:.2f}" xml:space="preserve">{STYLE}\n'
        f'<rect width="{W}" height="{length:.2f}" fill="#fff"/>\n{body}\n</svg>\n'
    )


def page_svg(r, label):
    """One roll page: the receipt rotated to lie across the 210 mm width."""
    body, length = r.body()
    x0 = (PAGE_W - length) / 2
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{PAGE_W}mm" height="{PAGE_H}mm" '
        f'viewBox="0 0 {PAGE_W} {PAGE_H}" xml:space="preserve">{STYLE}\n'
        f'<text x="2" y="{PAGE_H - 2}" font-size="2.5" fill="#999" style="fill:#999">{label}</text>\n'
        f'<g transform="translate({x0:.2f},{PAGE_H - 5}) rotate(-90)">\n'
        f'<rect width="{W}" height="{length:.2f}" fill="none" stroke="#aaa" '
        f'stroke-width="0.25" stroke-dasharray="2 1.5"/>\n{body}\n</g>\n</svg>\n'
    )


# --- One builder per country -------------------------------------------------

def italy():
    r = Receipt("it-IT")
    its = items()
    rates = {"basic": 4, "food": 10, "coffee": 22, "drink": 22}
    total = sum(i.paid for i in its)
    vat = sum(v for _, _, v, _ in vat_table(its, rates))
    r.c("LIGGL", True, 7)
    r.c("Liggl Italia S.r.l.")
    r.c("Via dei Mercanti 12 - 10121 Torino")
    r.c("P.IVA 12345678901")
    r.gap()
    r.c("DOCUMENTO COMMERCIALE", True)
    r.c("di vendita o prestazione")
    r.gap()
    r.row("DESCRIZIONE", ("IVA", 25), ("PREZZO(€)", 36))
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} x {money(i.unit)}")
        r.row(i.name, (rate_str(rates[i.cls]), 25), (money(i.gross), 36))
        if i.discount:
            r.row(f"Sconto Art. {DISCOUNT[i.name][0]}%", (money(-i.discount), 36))
    r.rule()
    r.row("SUBTOTALE", (money(total), 36))
    r.row("TOTALE COMPLESSIVO", (money(total), BIG_COLS), bold=True, size=BIG)
    r.row("DI CUI IVA", (money(vat), 36))
    r.row("Pagamento elettronico", (money(total), 36))
    r.row("Importo pagato", (money(total), 36))
    r.gap()
    r.c("28/11/2026 18:42  DOC.N. 0412-0087")
    r.c("RT 99MEX012345")
    r.gap()
    r.c("GRAZIE E ARRIVEDERCI", True)
    return r, total


def spain():
    r = Receipt("es-ES")
    # Mercadona-like: units column, no discounts, one weighed item instead of the pizza.
    its = [i for i in items(discounts=False) if i.name != "PIZZA MARGHERITA"]
    its.append(Item("AVOCADO", 499, "food", weight=0.499))
    rates = {"basic": 4, "food": 10, "coffee": 10, "drink": 21}
    total = sum(i.paid for i in its)
    table = vat_table(its, rates)
    r.c("LIGGL", True, 7)
    r.c("Liggl Supermercados S.A.U.")
    r.c("C/ Mayor 21, 28013 Madrid")
    r.c("CIF A-12345675")
    r.gap()
    r.c("28/11/2026 18:42  OP: 104512")
    r.c("FACTURA SIMPLIFICADA", True)
    r.c("N.º 2574-012-093847")
    r.gap()
    r.row("Descripción", ("P. Unit", 27), ("Importe", 36))
    for i in its:
        if i.weight is not None:
            r.row(f"1 {i.name}")
            r.row(f"  {i.weight:.3f} kg".replace(".", ","), (f"{money(i.unit)} €/kg", 27), (money(i.gross), 36))
        elif i.qty > 1:
            r.row(f"{i.qty} {i.name}", (money(i.unit), 27), (money(i.gross), 36))
        else:
            r.row(f"1 {i.name}", (money(i.gross), 36))
    r.rule()
    r.row("TOTAL (€)", (money(total), BIG_COLS), bold=True, size=BIG)
    r.row("TARJETA BANCARIA", (money(total), 36))
    r.gap()
    r.row("IVA", ("BASE IMP. (€)", 25), ("CUOTA (€)", 36))
    for rate, net, vat, _ in table:
        r.row(rate_str(rate), (money(net), 25), (money(vat), 36))
    r.row("TOTAL", (money(sum(t[1] for t in table)), 25), (money(sum(t[2] for t in table)), 36))
    r.gap()
    r.c("GRACIAS POR SU VISITA", True)
    return r, total


def germany():
    r = Receipt("de-DE")
    its = items()
    rates = {"basic": 7, "food": 7, "coffee": 7, "drink": 19}
    letter = {7: "A", 19: "B"}
    total = sum(i.paid for i in its)
    table = vat_table(its, rates)
    r.c("LIGGL", True, 7)
    r.c("Liggl Vertriebs-GmbH & Co. KG")
    r.c("Hauptstraße 5, 10115 Berlin")
    r.c("USt-IdNr. DE123456789")
    r.gap()
    r.row("", ("EUR", 34))
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} x {money(i.unit)}")
        r.row(i.name, (f"{money(i.gross)} {letter[rates[i.cls]]}", 36))
        if i.discount:
            r.row(f"Rabatt {DISCOUNT[i.name][0]}%", (money(-i.discount), 34))
    r.rule()
    r.row("zu zahlen", (money(total), BIG_COLS), bold=True, size=BIG)
    r.row("Kartenzahlung", (money(total), 34))
    r.gap()
    r.row("MWST%", ("MWST", 17), ("Netto", 27), ("Brutto", 36))
    for rate, net, vat, gross in table:
        r.row(f"{letter[rate]} {rate} %", (money(vat), 17), (money(net), 27), (money(gross), 36))
    r.gap()
    r.c("28.11.26 18:42  Filiale 0412")
    r.gap()
    r.c("Vielen Dank für Ihren Einkauf", True)
    return r, total


def france():
    r = Receipt("fr-FR")
    its = items()
    rates = {"basic": 5.5, "food": 5.5, "coffee": 5.5, "drink": 5.5}
    total = sum(i.paid for i in its)
    table = vat_table(its, rates)
    r.c("LIGGL", True, 7)
    r.c("Liggl France SNC")
    r.c("12 rue des Lilas, 75011 Paris")
    r.c("SIRET 123 456 789 00012")
    r.gap()
    r.c("TICKET DE CAISSE", True)
    r.gap()
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} x {money(i.unit)}")
        r.row(i.name, (money(i.gross), 36))
        if i.discount:
            r.row(f"REMISE {DISCOUNT[i.name][0]}%", (money(-i.discount), 36))
    r.rule()
    r.row("TOTAL TTC", (money(total), BIG_COLS), bold=True, size=BIG)
    r.row("CARTE BANCAIRE", (money(total), 36))
    r.gap()
    r.row("TVA", ("HT", 19), ("TVA", 27), ("TTC", 36))
    for rate, net, vat, gross in table:
        r.row(rate_str(rate), (money(net), 19), (money(vat), 27), (money(gross), 36))
    r.gap()
    r.c("28/11/2026 18:42  CAISSE 03")
    r.gap()
    r.c("MERCI DE VOTRE VISITE", True)
    return r, total


def portugal():
    r = Receipt("pt-PT")
    its = items()
    rates = {"basic": 6, "food": 13, "coffee": 23, "drink": 23}
    letter = {6: "A", 13: "B", 23: "C"}
    total = sum(i.paid for i in its)
    table = vat_table(its, rates)
    r.c("LIGGL", True, 7)
    r.c("Liggl Portugal, Lda.")
    r.c("Rua das Flores 10, 1200-195 Lisboa")
    r.c("NIF: 500 100 145")
    r.gap()
    r.c("FATURA SIMPLIFICADA", True)
    r.c("FS 0412/093847")
    r.gap()
    r.row("Descrição", ("IVA", 29), ("Valor", 36))
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} X {money(i.unit)}")
        r.row(i.name, (letter[rates[i.cls]], 29), (money(i.gross), 36))
        if i.discount:
            r.row("Desconto Imediato", (money(-i.discount), 36))
    r.rule()
    r.row("TOTAL A PAGAR", (money(total), BIG_COLS), bold=True, size=BIG)
    r.row("Multibanco", (money(total), 36))
    r.row("Troco", (money(0), 36))
    r.gap()
    r.row("Taxa", ("Base", 25), ("IVA", 36))
    for rate, net, vat, _ in table:
        r.row(f"{letter[rate]} {rate}%", (money(net), 25), (money(vat), 36))
    r.gap()
    r.c("Contribuinte: Consumidor final")
    r.c("2026-11-28 18:42")
    r.gap()
    r.c("Obrigado pela preferência", True)
    return r, total


def united_kingdom():
    r = Receipt("en-GB")
    its = items(dot_decimals=True)
    rates = {"basic": 0, "food": 0, "coffee": 0, "drink": 20}
    letter = {0: "A", 20: "B"}
    total = sum(i.paid for i in its)
    table = vat_table(its, rates)
    r.c("LIGGL", True, 7)
    r.c("Liggl GB Ltd")
    r.c("12 Station Road, Leeds LS1 4AB")
    r.c("VAT No. GB 123 4567 89")
    r.gap()
    r.row("", ("£", 34))
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} x {money(i.unit, '.')}")
        r.row(i.name, (f"{money(i.gross, '.')} {letter[rates[i.cls]]}", 36))
        if i.discount:
            r.row(f"Discount {DISCOUNT[i.name][0]}%", (money(-i.discount, "."), 34))
    r.rule()
    r.row("TOTAL", (money(total, "."), BIG_COLS), bold=True, size=BIG)
    r.row("VISA DEBIT", ("£" + money(total, "."), 34))
    r.gap()
    r.row("VAT", ("RATE", 14), ("NET", 25), ("VAT", 36))
    for rate, net, vat, _ in table:
        r.row(letter[rate], (f"{rate}%", 14), (money(net, "."), 25), (money(vat, "."), 36))
    r.gap()
    r.c("28/11/26 18:42  Store 0412")
    r.gap()
    r.c("Thank you for shopping at Liggl", True)
    return r, total


def united_states():
    r = Receipt("en-US")
    its = items(dot_decimals=True)
    subtotal = sum(i.paid for i in its)
    # Groceries are exempt; soda pays the full rate (New York City).
    tax = round(sum(i.paid for i in its if i.cls == "drink") * 8.875 / 100)
    total = subtotal + tax
    r.c("LIGGL", True, 7)
    r.c("Store #0412")
    r.c("120 Main St, Arlington, VA 22201")
    r.gap()
    for i in its:
        if i.qty > 1:
            r.row(f"{i.qty} x {money(i.unit, '.')}")
        r.row(i.name, (money(i.gross, "."), 36))
        if i.discount:
            r.row("SAVINGS", (money(-i.discount, "."), 36))
    r.rule()
    r.row("SUBTOTAL", (money(subtotal, "."), 36))
    r.row("TAX 8.875%", (money(tax, "."), 36))
    r.row("TOTAL", ("$" + money(total, "."), BIG_COLS), bold=True, size=BIG)
    r.row("VISA", (money(total, "."), 36))
    r.gap()
    r.c("11/28/26 6:42 PM  STORE 0412")
    r.gap()
    r.c("THANK YOU FOR SHOPPING", True)
    return r, total


BUILDERS = [italy, spain, germany, france, portugal, united_kingdom, united_states]


def main():
    OUT_DIR.mkdir(exist_ok=True)
    pages = []
    receipts = [b() for b in BUILDERS]
    # A spare Italian copy: it is the main one.
    receipts.append((receipts[0][0], receipts[0][1]))
    for n, (r, total) in enumerate(receipts, start=1):
        spare = n == len(receipts)
        label = r.locale + (" (spare)" if spare else "")
        if not spare:
            (OUT_DIR / f"{r.locale}.svg").write_text(upright_svg(r), encoding="utf-8")
        page = OUT_DIR / f"page-{n:02d}.svg"
        page.write_text(page_svg(r, label), encoding="utf-8")
        pages.append(str(page))
        print(f"{label:16} total {money(total)}  length {r.body()[1]:.0f} mm")
    subprocess.run(["rsvg-convert", "-f", "pdf", "-o", str(PDF), *pages], check=True)
    for p in pages:
        Path(p).unlink()
    print(f"-> {PDF.relative_to(HERE.parent)}")


if __name__ == "__main__":
    main()

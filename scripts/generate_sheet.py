"""Genera Aula21_Control_Sheets.xlsx (para importar a Google Sheets).

Fórmulas escritas en dialecto Google Sheets. El archivo se importa en
Google Sheets: Archivo > Importar > Subir. No necesita macros ni scripts.
"""
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment
from openpyxl.worksheet.datavalidation import DataValidation

OUT = "/home/extra/repositorios/aula21-productividad/Aula21_Control_Sheets.xlsx"

AMARILLO = PatternFill("solid", fgColor="FFF2CC")
VERDE = PatternFill("solid", fgColor="D9EAD3")
AZUL = PatternFill("solid", fgColor="CFE2F3")
GRIS = PatternFill("solid", fgColor="EADFCF")
NEGRA = Font(bold=True, color="000000")
TITULO = Font(bold=True, size=14)

wb = Workbook()

# ---------------------------------------------------------------- CONFIG
cfg = wb.active
cfg.title = "CONFIG"
cfg.sheet_properties.tabColor = "999999"
cfg.sheet_view.showGridLines = False
cfg["A1"] = "CONFIG — edita solo cuando cambie el personal o el catálogo"
cfg["A1"].font = TITULO
cfg["A2"] = "Estado: Activo = aparece en el cierre | Libre = no aparece hoy (conserva historial) | Inactivo = no aparece más (conserva historial)"

cfg["A3"], cfg["B3"], cfg["C3"], cfg["D3"] = "Nombre (comandas)", "Rol", "Estado", "Alias (otro chef)"
for c in "ABCD":
    cfg[f"{c}3"].font = NEGRA
    cfg[f"{c}3"].fill = AZUL

personas = [
    ("María", "Mesero", "Activo", ""),
    ("lyceth", "Mesero", "Activo", "Liseth"),
    ("Sergio", "Mesero", "Activo", ""),
    ("administración", "Mesero", "Activo", ""),
    ("Kelly", "Mesero", "Activo", "Kely"),
    ("Jeremías", "Mesero", "Activo", ""),
    ("jexciel", "Mesero", "Activo", "Jegciel"),
    ("Yesmar", "Mesero", "Activo", ""),
    ("Jesús", "Barra", "Activo", ""),
    ("Ender", "Barra", "Activo", ""),
    ("Ali", "Cocina", "Activo", ""),
    ("Allan", "Cocina", "Activo", ""),
    ("Carlos", "Cocina", "Activo", ""),
    ("René", "Cocina", "Activo", ""),
    ("Anthony", "Cocina", "Activo", ""),
    ("Gressy", "Caja", "Activo", ""),
    ("Majo", "Caja", "Activo", ""),
    ("Margarito", "Seguridad", "Activo", ""),
    ("Yelimar", "Mantenimiento", "Activo", ""),
    ("Yovanka", "Mantenimiento", "Activo", ""),
]
for r, p in enumerate(personas, start=4):
    for i, v in enumerate(p):
        cfg.cell(row=r, column=i + 1, value=v)
    for col in (2, 3):
        cfg.cell(row=r, column=col).fill = AMARILLO

dv_estado = DataValidation(type="list", formula1='"Activo,Libre,Inactivo"', allow_blank=True)
cfg.add_data_validation(dv_estado)
dv_estado.add("C4:C60")
dv_rol = DataValidation(type="list", formula1='"Mesero,Barra,Cocina,Caja,Seguridad,Mantenimiento,Otro"', allow_blank=True)
cfg.add_data_validation(dv_rol)
dv_rol.add("B4:B60")

# Helper: meseros activos -> alimenta el dropdown del cierre
cfg["E3"] = "Meseros activos (auto)"
cfg["E3"].font = NEGRA
cfg["E4"] = '=FILTER(A4:A; B4:B="Mesero"; C4:C="Activo")'

# Catálogo de insumos
cfg["H3"], cfg["I3"], cfg["J3"] = "Insumo", "Unidad", "Categoría"
for c in "HIJ":
    cfg[f"{c}3"].font = NEGRA
    cfg[f"{c}3"].fill = AZUL
items = [
    ("Pan de hamburguesa", "UND", "Panes"),
    ("Pan de sándwich", "UND", "Panes"),
    ("Pan biache", "UND", "Panes"),
    ("Tomates", "UND", "Vegetales"),
    ("Zanahoria", "UND", "Vegetales"),
    ("Pepinillo / Pepinos", "UND", "Vegetales"),
    ("Pimentón", "UND", "Vegetales"),
    ("Lechuga", "UND", "Vegetales"),
    ("Perejil", "UND", "Vegetales"),
    ("Plátano", "UND", "Vegetales"),
    ("Papas", "UND", "Vegetales"),
    ("Repollo verde (entero)", "UND", "Vegetales"),
    ("Repollo morado (entero)", "UND", "Vegetales"),
    ("Bolsa de aliños", "UND", "Secos"),
]
for r, it in enumerate(items, start=4):
    for i, v in enumerate(it):
        cfg.cell(row=r, column=8 + i, value=v)
    for col in (8, 9, 10):
        cfg.cell(row=r, column=col).fill = AMARILLO

cfg["L3"] = "Categorías (dropdown)"
cfg["L3"].font = NEGRA
cats = ["Vegetales", "Panes", "Proteínas", "Lácteos", "Secos", "Bebidas", "Envases", "Completo", "Otro"]
for r, c in enumerate(cats, start=4):
    cfg.cell(row=r, column=12, value=c)

for col, w in {"A": 20, "B": 16, "C": 12, "D": 18, "E": 20, "H": 24, "I": 9, "J": 12, "L": 16}.items():
    cfg.column_dimensions[col].width = w

# ---------------------------------------------------------------- CIERRE
ci = wb.create_sheet("CIERRE")
ci.sheet_properties.tabColor = "F6B26B"
ci.sheet_view.showGridLines = False
ci["A1"] = "CIERRE DIARIO DE PLATOS — AULA 21"
ci["A1"].font = TITULO
ci["A2"] = "Edita AMARILLO. Copia la celda VERDE y pégala en WhatsApp."

ci["A3"], ci["B3"] = "Fecha/Hora real", "=NOW()"
ci["A4"], ci["B4"] = "Fecha efectiva turno", "=IF(HOUR(B3)<5; INT(B3)-1; INT(B3))"
ci["A5"], ci["B5"] = "Texto fecha", '=TEXT(B4; "dddd dd, mmmm yyyy")'
ci["B4"].number_format = "yyyy-mm-dd"
ci["A3"].font = NEGRA
ci["A4"].font = NEGRA
ci["A5"].font = NEGRA

ci["A8"], ci["B8"], ci["C8"], ci["D8"] = "Mesero (elegir)", "Platos", "Línea WhatsApp", "Helper historial"
for c in "ABCD":
    ci[f"{c}8"].font = NEGRA
    ci[f"{c}8"].fill = AZUL

for r in range(9, 26):
    ci[f"B{r}"].fill = AMARILLO
    ci[f"C{r}"] = (
        f'=IF($B{r}=""; ""; IF($B{r}=0; ""; '
        f'IF(RANK($B{r}; $B$9:$B$25; 0)=1; "🥇 "; '
        f'IF(RANK($B{r}; $B$9:$B$25; 0)=2; "🥈 "; "🏅 ")) '
        f'& $A{r} & ": " & $B{r} & IF($B{r}=1; " plato"; " platos")))'
    )
    ci[f"D{r}"] = f'=IF($A{r}=""; ""; TEXT($B$4; "yyyy-mm-dd") & "|" & $A{r} & "|" & $B{r})'

dv_mes = DataValidation(type="list", formula1="CIERRE!$J$4:$J$25", allow_blank=True)
ci.add_data_validation(dv_mes)
dv_mes.add("A9:A25")

# Tabla ordenada automáticamente (medallas ya calculadas en C)
ci["F8"], ci["G8"], ci["H8"] = "Mesero", "Platos", "Línea ordenada"
for c in "FGH":
    ci[f"{c}8"].font = NEGRA
    ci[f"{c}8"].fill = GRIS
ci["F9"] = '=IFERROR(SORT(FILTER(A9:C25; B9:B25>0); 2; FALSE); "")'

ci["J3"] = "Meseros activos (auto)"
ci["J3"].font = NEGRA
ci["J4"] = '=FILTER(CONFIG!$A$4:$A; CONFIG!$B$4:$B="Mesero"; CONFIG!$C$4:$C="Activo")'

ci["A27"] = "TOTAL PLATOS"
ci["A27"].font = NEGRA
ci["B27"] = "=SUM(B9:B25)"
ci["B27"].font = NEGRA

ci.merge_cells("A29:H33")
ci["A29"] = (
    '="📊 REPORTE DE CIERRE — AULA 21" & CHAR(10) '
    '& "🗓️ FECHA: " & B5 & CHAR(10) '
    '& "Venta total del día: " & B27 & " platos 👥" & CHAR(10) '
    '& "CONTEO FINAL DE PLATOS VENDIDOS" & CHAR(10) '
    '& TEXTJOIN(CHAR(10); TRUE; H9:H25)'
)
ci["A29"].fill = VERDE
ci["A29"].font = Font(bold=True, size=11)
ci["A29"].alignment = Alignment(wrap_text=True, vertical="top")

for col, w in {"A": 22, "B": 11, "C": 34, "D": 30, "E": 3, "F": 16, "G": 10, "H": 34}.items():
    ci.column_dimensions[col].width = w
ci.freeze_panes = "A9"

# ------------------------------------------------- REQUISICIÓN / ASISTENCIA
rq = wb.create_sheet("REQUISICIÓN")
rq.sheet_properties.tabColor = "6FA8DC"
rq.sheet_view.showGridLines = False
rq["A1"] = "REQUISICIÓN / ASISTENCIA — AULA 21"
rq["A1"].font = TITULO
rq["A2"] = "Elige el área, edita AMARILLO y copia la celda VERDE. El historial se llena solo."

rq["A3"], rq["B3"] = "Fecha/Hora conteo", "=NOW()"
rq["A4"], rq["B4"] = "Área / Tipo", "Vegetales"
rq["A3"].font = NEGRA
rq["A4"].font = NEGRA
rq["B4"].fill = AMARILLO
dv_area = DataValidation(type="list", formula1='"Vegetales,Panes,Proteínas,Lácteos,Secos,Bebidas,Envases,Completo,Otro"', allow_blank=True)
rq.add_data_validation(dv_area)
dv_area.add("B4")

hdr = ["Insumo", "Unidad", "Conteo anterior", "Conteo actual", "Variación", "Estado", "Línea WhatsApp", "Helper historial"]
for i, h in enumerate(hdr, start=1):
    c = rq.cell(row=6, column=i, value=h)
    c.font = NEGRA
    c.fill = AZUL

# FILTER va SOLO en la fila 7: derrama hacia abajo en Google Sheets.
rq["A7"] = '=IFERROR(FILTER(CONFIG!$H$4:$H; CONFIG!$J$4:$J=$B$4); "")'
rq["B7"] = '=IFERROR(FILTER(CONFIG!$I$4:$I; CONFIG!$J$4:$J=$B$4); "")'

for r in range(7, 36):
    rq[f"C{r}"].fill = AMARILLO
    rq[f"D{r}"].fill = AMARILLO
    rq[f"E{r}"] = f'=IF($D{r}=""; ""; $D{r}-$C{r})'
    rq[f"F{r}"] = f'=IF($D{r}=""; ""; IF($E{r}<0; "⚠️ PEDIR"; "✅ OK"))'
    rq[f"G{r}"] = f'=IF(OR($A{r}=""; $D{r}=""); ""; $A{r} & ": " & $D{r} & " " & $B{r} & " — " & $F{r})'
    rq[f"H{r}"] = (
        f'=IF($A{r}=""; ""; TEXT($B$3; "yyyy-mm-dd hh:mm") & "|" '
        f'& $B$4 & "|" & $A{r} & "|" & $D{r} & "|" & $F{r})'
    )

rq.merge_cells("A38:H43")
rq["A38"] = (
    '="🧊 REQUISICIÓN / ASISTENCIA — AULA 21" & CHAR(10) '
    '& "🗓️ " & TEXT(B3; "dd/mm/yyyy hh:mm") & CHAR(10) '
    '& "📍 " & B4 & CHAR(10) '
    '& TEXTJOIN(CHAR(10); TRUE; G7:G35)'
)
rq["A38"].fill = VERDE
rq["A38"].font = Font(bold=True, size=11)
rq["A38"].alignment = Alignment(wrap_text=True, vertical="top")

for col, w in {"A": 25, "B": 9, "C": 15, "D": 15, "E": 12, "F": 14, "G": 38, "H": 42}.items():
    rq.column_dimensions[col].width = w
rq.freeze_panes = "A7"

# ---------------------------------------------------------------- HISTORIAL
hi = wb.create_sheet("HISTORIAL")
hi.sheet_properties.tabColor = "93C47D"
hi.sheet_view.showGridLines = False
hi["A1"] = "HISTORIAL — se llena solo con fórmulas (no editar)"
hi["A1"].font = TITULO
hi["A2"] = "Cada cierre y cada requisición aparece aquí automáticamente."

hi["A4"], hi["B4"], hi["C4"] = "Fecha turno", "Mesero", "Platos"
for c in "ABC":
    hi[f"{c}4"].font = NEGRA
    hi[f"{c}4"].fill = AZUL
hi["A5"] = '=IFERROR(ARRAYFORMULA(SPLIT(FILTER(CIERRE!$D$9:$D$25; CIERRE!$D$9:$D$25<>""); "|")); "")'

hi["E4"], hi["F4"] = "Mesero", "Total platos"
for c in "EF":
    hi[f"{c}4"].font = NEGRA
    hi[f"{c}4"].fill = AZUL
for r in range(5, 25):
    hi[f"E{r}"] = f'=IF(CONFIG!A{r}=""; ""; CONFIG!A{r})'
    hi[f"F{r}"] = f'=IF($E{r}=""; ""; SUMIF($B$5:$B$204; $E{r}; $C$5:$C$204))'

hi["H4"], hi["I4"] = "Fecha (mes actual)", "Platos"
for c in "HI":
    hi[f"{c}4"].font = NEGRA
    hi[f"{c}4"].fill = AZUL
for r in range(5, 36):
    hi[f"H{r}"] = f"=DATE(YEAR(TODAY()); MONTH(TODAY()); {r-4})"
    hi[f"H{r}"].number_format = "yyyy-mm-dd"
    hi[f"I{r}"] = f'=SUMIF($A$5:$A$204; $H{r}; $C$5:$C$204)'

hi["A60"] = "REQUISICIONES / ASISTENCIA"
hi["A60"].font = NEGRA
hi["A61"], hi["B61"], hi["C61"], hi["D61"], hi["E61"] = "Fecha/Hora", "Área", "Insumo", "Conteo", "Estado"
for c in "ABCDE":
    hi[f"{c}61"].font = NEGRA
    hi[f"{c}61"].fill = AZUL
hi["A62"] = '=IFERROR(ARRAYFORMULA(SPLIT(FILTER(REQUISICIÓN!$H$7:$H$35; REQUISICIÓN!$H$7:$H$35<>""); "|")); "")'

for col, w in {"A": 22, "B": 18, "C": 12, "D": 4, "E": 18, "F": 14, "G": 4, "H": 20, "I": 12}.items():
    hi.column_dimensions[col].width = w

# ---------------------------------------------------------------- DASHBOARD
da = wb.create_sheet("DASHBOARD")
da.sheet_properties.tabColor = "8E7CC3"
da.sheet_view.showGridLines = False
da["A1"] = "DASHBOARD AULA 21"
da["A1"].font = TITULO
da["A3"], da["B3"] = "Total platos del mes", '=SUMIFS($C$5:$C$204; $A$5:$A$204; ">="&DATE(YEAR(TODAY()); MONTH(TODAY()); 1))'
da["A4"], da["B4"] = "Total platos de la semana", '=SUMIFS($C$5:$C$204; $A$5:$A$204; ">="&TODAY()-WEEKDAY(TODAY())+1; $A$5:$A$204; "<="&TODAY()+7-WEEKDAY(TODAY()))'
da["A5"], da["B5"] = "Días registrados", '=COUNTIF($I$5:$I$35; ">0")'
da["A6"], da["B6"] = "Mejor mesero (mes)", '=IFERROR(INDEX($E$5:$E$24; MATCH(MAX($F$5:$F$24); $F$5:$F$24; 0)); "sin datos")'
da["A7"], da["B7"] = "Alertas de reposición", '=COUNTIF(REQUISICIÓN!$F$7:$F$35; "⚠️ PEDIR")'
for r in range(3, 8):
    da[f"A{r}"].font = NEGRA
    da[f"B{r}"].fill = VERDE
    da[f"B{r}"].font = Font(bold=True, size=12)
da.column_dimensions["A"].width = 28
da.column_dimensions["B"].width = 20

# ---------------------------------------------------------------- HORARIO
ho = wb.create_sheet("HORARIO (solo referencia)")
ho.sheet_properties.tabColor = "CCCCCC"
ho.sheet_view.showGridLines = False
ho["A1"] = "HORARIO — SOLO REFERENCIA (lo pasa el otro chef)"
ho["A1"].font = TITULO
ho["A2"] = "Esta pestaña NO alimenta ninguna fórmula. Se reemplaza cada semana. El conteo usa CONFIG + elección diaria en CIERRE."
horario = """*🗓️ DÍAS LIBRES Y TURNOS (23 al 29 de noviembre)*

*🍽️ MESONEROS*
🔹 Lunes 23: Kely, Jeremías
🔹 Martes 24: Jegciel, Liseth, Yesmar
🔹 Miércoles 25: Sergio, María
☀️ Turno de la mañana: Sergio (Lunes 23 / Martes 24 / Jueves 26 al Domingo 29), Liseth (Miércoles 25)

*🍹 BARRA 🍻*
🔹 Lunes 23 y martes 24: Jesús
🔹 Domingo 29 y miércoles 25: Ender

*👨‍🍳 COCINA 🍽️*
🔹 Lunes 23: Ali, Allan
🔹 Martes 24: Carlos
🔹 Miércoles 25: René, Anthony

*💵 CAJA 🧾*
🔹 Martes 24: Gressy
🔹 Miércoles 25: Majo

*🛡️ SEGURIDAD*
🔹 Lunes 23: Margarito
🔹 Martes 24: René

*🧹 MANTENIMIENTO*
🔹 Lunes 23: Yelimar
🔹 Martes 24: Yovanka"""
for i, line in enumerate(horario.split("\n"), start=4):
    ho[f"A{i}"] = line
ho.column_dimensions["A"].width = 100

# OOXML (.xlsx) exige COMA como separador de argumentos, aunque Google Sheets
# en español muestre punto y coma en la UI. Sin esto: Err:508 en cada fórmula.
for ws in wb.worksheets:
    for row in ws.iter_rows():
        for cell in row:
            if isinstance(cell.value, str) and cell.value.startswith("="):
                cell.value = cell.value.replace(";", ",")

wb.save(OUT)
print("Generado:", OUT)

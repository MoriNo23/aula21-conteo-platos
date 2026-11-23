"""Genera la planilla Aula21 para LIBREOFFICE / COLLABORA (formato ODS).

Sin FILTER/SORT/TEXTJOIN/ARRAYFORMULA/SPLIT: esas funciones no existen en
LibreOffice y daban #¿NOMBRE?. Se usan INDEX/MATCH/COUNTIF/SUMIF, soportadas
por LibreOffice Calc, Collabora Office, Google Sheets y Excel.

Salida: Aula21_Control.ods  (y Aula21_Control.xlsx comoextra para Google Sheets)
"""
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment
from openpyxl.worksheet.datavalidation import DataValidation

OUT_XLSX = "/home/extra/repositorios/aula21-productividad/Aula21_Control.xlsx"
OUT_ODS_DIR = "/home/extra/repositorios/aula21-productividad"

AMARILLO = PatternFill("solid", fgColor="FFF2CC")
VERDE = PatternFill("solid", fgColor="D9EAD3")
AZUL = PatternFill("solid", fgColor="CFE2F3")
GRIS = PatternFill("solid", fgColor="EADFCF")
NEGRA = Font(bold=True)
TITULO = Font(bold=True, size=14)

wb = Workbook()

# ------------------------------------------------------------------ CONFIG
cfg = wb.active
cfg.title = "CONFIG"
cfg.sheet_properties.tabColor = "999999"
cfg.sheet_view.showGridLines = False
cfg["A1"] = "CONFIG — edita cuando cambie personal o catálogo"
cfg["A1"].font = TITULO
cfg["A2"] = "Estado: Activo = aparece en cierre | Libre = no aparece hoy (conserva historial) | Inactivo = no aparece más (conserva historial)"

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
for r, c in enumerate(["Vegetales", "Panes", "Proteínas", "Lácteos", "Secos", "Bebidas", "Envases", "Completo", "Otro"], start=4):
    cfg.cell(row=r, column=12, value=c)

# auxiliar M: indice secuencial de meseros ACTIVOS
cfg["M3"] = "# Mesero activo"
for r in range(4, 61):
    cfg[f"M{r}"] = (
        f'=IF(A{r}="", "", IF(AND(B{r}="Mesero", C{r}="Activo"), '
        f'COUNTIFS($B$4:B{r}, "Mesero", $C$4:C{r}, "Activo"), ""))'
    )
# auxiliar N: indice secuencial de insumos por categoria
cfg["N3"] = "# en categoria"
for r in range(4, 61):
    cfg[f"N{r}"] = f'=IF(H{r}="", "", COUNTIF($J$4:J{r}, J{r}))'

for col, w in {"A": 20, "B": 16, "C": 12, "D": 18, "H": 24, "I": 9, "J": 12, "L": 16, "M": 14, "N": 14}.items():
    cfg.column_dimensions[col].width = w

# ------------------------------------------------------------------ CIERRE
ci = wb.create_sheet("CIERRE")
ci.sheet_properties.tabColor = "F6B26B"
ci.sheet_view.showGridLines = False
ci["A1"] = "CIERRE DIARIO DE PLATOS — AULA 21"
ci["A1"].font = TITULO
ci["A2"] = "Edita AMARILLO. Copia la celda VERDE y pégala en WhatsApp."

ci["A3"], ci["B3"] = "Fecha/Hora real", "=NOW()"
ci["A4"], ci["B4"] = "Fecha efectiva turno", "=IF(HOUR(B3)<5, INT(B3)-1, INT(B3))"
ci["A5"], ci["B5"] = "Texto fecha", '=TEXT(B4, "dddd dd, mmmm yyyy")'
ci["B4"].number_format = "yyyy-mm-dd"
for c in "ABC":
    ci[f"{c}3"].font = NEGRA

ci["A8"], ci["B8"], ci["C8"], ci["D8"] = "Mesero (elegir)", "Platos", "Línea WhatsApp", "Helper historial"
for c in "ABCD":
    ci[f"{c}8"].font = NEGRA
    ci[f"{c}8"].fill = AZUL

# J = numeros 1..22 ; K = nombre del mesero activo n (INDEX/MATCH sobre M)
ci["J3"] = "N"
ci["K3"] = "Mesero activo"
for n in range(1, 23):
    r = 3 + n
    ci[f"J{r}"] = n
    ci[f"K{r}"] = (
        f'=IFERROR(INDEX(CONFIG!$A$4:$A$60, '
        f'MATCH(J{r}, CONFIG!$M$4:$M$60, 0)), "")'
    )

for r in range(9, 26):
    ci[f"B{r}"].fill = AMARILLO
    # Puesto = 1 + cuantos tienen mas platos + cuantos empatan y van antes (A-Z)
    ci[f"P{r}"] = (
        f'=IF($B{r}=0, "", COUNTIF($B$9:$B$25, ">"&$B{r}) + '
        f'COUNTIFS($B$9:$B$25, $B{r}, $A$9:$A$25, "<"&$A{r}) + 1)'
    )
    ci[f"C{r}"] = (
        f'=IF($B{r}=0, "", IF(P{r}=1, "🥇 ", IF(P{r}=2, "🥈 ", "🏅 ")) '
        f'& $A{r} & ": " & $B{r} & IF($B{r}=1, " plato", " platos"))'
    )
    ci[f"D{r}"] = f'=IF($A{r}="", "", TEXT($B$4, "yyyy-mm-dd") & "|" & $A{r} & "|" & $B{r})'

dv_mes = DataValidation(type="list", formula1="CIERRE!$K$4:$K$25", allow_blank=True)
ci.add_data_validation(dv_mes)
dv_mes.add("A9:A25")

ci["A27"] = "TOTAL PLATOS"
ci["A27"].font = NEGRA
ci["B27"] = "=SUM(B9:B25)"
ci["B27"].font = NEGRA

# Q = linea ya formateada en orden de puesto (A29 no depende del orden de entrada)
ci["P8"] = "Puesto"
ci["Q8"] = "Línea ordenada"
for r in range(9, 26):
    ci[f"Q{r}"] = (
        f'=IFERROR(INDEX($C$9:$C$25, MATCH(ROW()-8, $P$9:$P$25, 0)), "")'
    )

lineas = ','.join([f'IF(Q{r}="", "", Q{r}&CHAR(10))' for r in range(9, 26)])
ci.merge_cells("A29:H33")
ci["A29"] = (
    '="📊 REPORTE DE CIERRE — AULA 21" & CHAR(10) '
    '& "🗓️ FECHA: " & B5 & CHAR(10) '
    '& "Venta total del día: " & B27 & " platos 👥" & CHAR(10) '
    '& "CONTEO FINAL DE PLATOS VENDIDOS" & CHAR(10) & CONCATENATE(' + lineas + ')'
)
ci["A29"].fill = VERDE
ci["A29"].font = Font(bold=True, size=11)
ci["A29"].alignment = Alignment(wrap_text=True, vertical="top")

for col, w in {"A": 22, "B": 11, "C": 34, "D": 30, "E": 3, "F": 6, "G": 6, "H": 6, "J": 6, "K": 18, "P": 8, "Q": 34}.items():
    ci.column_dimensions[col].width = w
ci.freeze_panes = "A9"

# ------------------------------------------------------------- REQUISICIÓN
rq = wb.create_sheet("REQUISICIÓN")
rq.sheet_properties.tabColor = "6FA8DC"
rq.sheet_view.showGridLines = False
rq["A1"] = "REQUISICIÓN / ASISTENCIA — AULA 21"
rq["A1"].font = TITULO
rq["A2"] = "Elige el área, edita AMARILLO y copia la celda VERDE."

rq["A3"], rq["B3"] = "Fecha/Hora (solo encabezado)", "=NOW()"
rq["A4"], rq["B4"] = "Área / Tipo", "Vegetales"
rq["A4"].font = NEGRA
rq["B4"].fill = AMARILLO
rq["A2"] = "Edita AMARILLO. En N escribe la fecha/hora DE CADA conteo (ej. 23/11/2026 10:30). Copia la celda VERDE."
rq["N6"] = "Fecha/Hora conteo"
rq["N6"].font = NEGRA
rq["N6"].fill = AZUL
dv_area = DataValidation(type="list", formula1='"Vegetales,Panes,Proteínas,Lácteos,Secos,Bebidas,Envases,Completo,Otro"', allow_blank=True)
rq.add_data_validation(dv_area)
dv_area.add("B4")

for i, h in enumerate(["Insumo", "Unidad", "Conteo anterior", "Conteo actual", "Variación", "Estado", "Línea WhatsApp", "Helper historial"], start=1):
    c = rq.cell(row=6, column=i, value=h)
    c.font = NEGRA
    c.fill = AZUL

# L = numero de item dentro del area (1..29) ; M = fila real en CONFIG via INDEX/MATCH doble
rq["L6"] = "#"
rq["M6"] = "Fila CONFIG"
for r in range(7, 36):
    rq[f"L{r}"] = r - 6
    rq[f"M{r}"] = (
        f'=IFERROR(INDEX(ROW(CONFIG!$N$4:$N$60), '
        f'MATCH(1, INDEX((CONFIG!$N$4:$N$60=L{r})*(CONFIG!$J$4:$J$60=$B$4), 0), 0)), "")'
    )
    rq[f"A{r}"] = f'=IF(M{r}="", "", INDEX(CONFIG!$H$4:$H$60, M{r}-3))'
    rq[f"B{r}"] = f'=IF(M{r}="", "", INDEX(CONFIG!$I$4:$I$60, M{r}-3))'
    rq[f"C{r}"].fill = AMARILLO
    rq[f"D{r}"].fill = AMARILLO
    rq[f"E{r}"] = f'=IF($D{r}="", "", $D{r}-$C{r})'
    rq[f"F{r}"] = f'=IF($D{r}="", "", IF($E{r}<0, "⚠️ PEDIR", "✅ OK"))'
    rq[f"G{r}"] = f'=IF(OR($A{r}="", $D{r}=""), "", $A{r} & ": " & $D{r} & " " & $B{r} & " — " & $F{r})'
    rq[f"N{r}"].fill = AMARILLO
    # La fecha va POR FILA (N), no en B3 compartida: si no, al cambiar B3
    # todas las filas del historial cambian de fecha retroactivamente.
    rq[f"H{r}"] = f'=IF(OR($G{r}="", $N{r}=""), "", TEXT($N{r}, "yyyy-mm-dd hh:mm") & "|" & $B$4 & "|" & $A{r} & "|" & $D{r} & "|" & $F{r})'

lineas_rq = ','.join([f'IF(G{r}="", "", G{r}&CHAR(10))' for r in range(7, 36)])
rq.merge_cells("A38:H43")
rq["A38"] = (
    '="🧊 REQUISICIÓN / ASISTENCIA — AULA 21" & CHAR(10) '
    '& "🗓️ " & IF(N7="", TEXT(B3, "dd/mm/yyyy hh:mm"), TEXT(N7, "dd/mm/yyyy hh:mm")) & CHAR(10) '
    '& "📍 " & B4 & CHAR(10) & CONCATENATE(' + lineas_rq + ')'
)
rq["A38"].fill = VERDE
rq["A38"].font = Font(bold=True, size=11)
rq["A38"].alignment = Alignment(wrap_text=True, vertical="top")

for col, w in {"A": 25, "B": 9, "C": 15, "D": 15, "E": 12, "F": 14, "G": 38, "H": 42, "L": 6, "M": 12, "N": 20}.items():
    rq.column_dimensions[col].width = w
rq.freeze_panes = "A7"

# --------------------------------------------------------------- HISTORIAL
hi = wb.create_sheet("HISTORIAL")
hi.sheet_properties.tabColor = "93C47D"
hi.sheet_view.showGridLines = False
hi["A1"] = "HISTORIAL — se llena solo (no editar)"
hi["A1"].font = TITULO
hi["A2"] = "Cada cierre y cada requisición aparece aquí automáticamente."

for col, h in zip("ABC", ["Fecha turno", "Mesero", "Platos"]):
    hi[f"{col}4"] = h
    hi[f"{col}4"].font = NEGRA
    hi[f"{col}4"].fill = AZUL
for i, r in enumerate(range(5, 45)):
    src = 9 + i
    hi[f"A{r}"] = f'=IF(CIERRE!D{src}="", "", LEFT(CIERRE!D{src}, 10))'
    hi[f"B{r}"] = f'=IF(CIERRE!D{src}="", "", MID(CIERRE!D{src}, 12, FIND("|", CIERRE!D{src}, 12)-12))'
    hi[f"C{r}"] = f'=IF(CIERRE!D{src}="", "", VALUE(MID(CIERRE!D{src}, FIND("|", CIERRE!D{src}, 12)+1, 20)))'

for col, h in zip("EF", ["Mesero", "Total platos"]):
    hi[f"{col}4"] = h
    hi[f"{col}4"].font = NEGRA
    hi[f"{col}4"].fill = AZUL
for r in range(5, 25):
    hi[f"E{r}"] = f'=IF(CONFIG!A{r-1}="", "", CONFIG!A{r-1})'
    hi[f"F{r}"] = f'=SUMIF($B$5:$B$44, $E{r}, $C$5:$C$44)'

for col, h in zip("HI", ["Fecha (mes actual)", "Platos"]):
    hi[f"{col}4"] = h
    hi[f"{col}4"].font = NEGRA
    hi[f"{col}4"].fill = AZUL
for r in range(5, 36):
    hi[f"H{r}"] = f"=DATE(YEAR(TODAY()), MONTH(TODAY()), {r-4})"
    hi[f"H{r}"].number_format = "yyyy-mm-dd"
    hi[f"I{r}"] = f'=SUMIF($A$5:$A$44, $H{r}, $C$5:$C$44)'

hi["A60"] = "REQUISICIONES / ASISTENCIA"
hi["A60"].font = NEGRA
for i, h in enumerate(["Fecha/Hora", "Área", "Insumo", "Conteo", "Estado"]):
    hi.cell(row=61, column=1+i, value=h).font = NEGRA
    hi.cell(row=61, column=1+i).fill = AZUL
for i, r in enumerate(range(62, 92)):
    src = 7 + i
    base = f'REQUISICIÓN!H{src}'
    # base = "YYYY-MM-DD HH:MM|area|insumo|conteo|estado"
    # el primer "|" esta en 17; FIND desde 18 localiza el 2º (tras area)
    p_area = f'FIND("|", {base}, 18)'
    p_item = f'FIND("|", {base}, {p_area}+1)'
    p_count = f'FIND("|", {base}, {p_item}+1)'
    hi[f"A{r}"] = f'=IF({base}="", "", LEFT({base}, 16))'
    hi[f"B{r}"] = f'=IF({base}="", "", MID({base}, 18, {p_area}-18))'
    hi[f"C{r}"] = f'=IF({base}="", "", MID({base}, {p_area}+1, {p_item}-{p_area}-1))'
    hi[f"D{r}"] = f'=IF({base}="", "", VALUE(MID({base}, {p_item}+1, {p_count}-{p_item}-1)))'
    hi[f"E{r}"] = f'=IF({base}="", "", MID({base}, {p_count}+1, 20))'
    # G: numero de semana ISO de la fecha (0 si fila vacia)
    hi[f"G{r}"] = f'=IF($A{r}="", 0, WEEKNUM(DATEVALUE(LEFT($A{r}, 10)), 2))'
    # H: 1 si fue marcado PEDIR en esa fila
    hi[f"H{r}"] = f'=IF($E{r}="⚠️ PEDIR", 1, 0)'

# ---- TOP REQUISICIÓN POR SEMANA (selector en K60) -------------------------
hi["J60"] = "Semana a analizar (nº)"
hi["J60"].font = NEGRA
hi["K60"] = "=WEEKNUM(TODAY(), 2)"
hi["K60"].fill = AMARILLO
hi["K60"].font = NEGRA
for col, h in zip("KLM", ["Insumo", "Veces PEDIR", "Conteo total"]):
    hi[f"{col}61"] = h
    hi[f"{col}61"].font = NEGRA
    hi[f"{col}61"].fill = AZUL
for r in range(62, 82):
    cfg_row = r - 58   # CONFIG fila 4 en adelante
    hi[f"K{r}"] = f'=IF(CONFIG!H{cfg_row}="", "", CONFIG!H{cfg_row})'
    hi[f"L{r}"] = (
        f'=IF($K{r}="", 0, SUMPRODUCT(($G$62:$G$91=$K$60)*'
        f'($H$62:$H$91=1)*($C$62:$C$91=$K{r})))'
    )
    hi[f"M{r}"] = (
        f'=IF($K{r}="", 0, SUMPRODUCT(($G$62:$G$91=$K$60)*'
        f'($C$62:$C$91=$K{r})*N($D$62:$D$91)))'
    )

for col, w in {"A": 22, "B": 18, "C": 12, "D": 12, "E": 14, "F": 14, "G": 8, "H": 8,
               "I": 12, "J": 24, "K": 24, "L": 14, "M": 14}.items():
    hi.column_dimensions[col].width = w

# ---------------------------------------------------------------- DASHBOARD
da = wb.create_sheet("DASHBOARD")
da.sheet_properties.tabColor = "8E7CC3"
da.sheet_view.showGridLines = False
da["A1"] = "DASHBOARD AULA 21"
da["A1"].font = TITULO
da["A3"], da["B3"] = "Total platos del mes", '=SUMIFS(HISTORIAL!$C$5:$C$44, HISTORIAL!$A$5:$A$44, ">="&DATE(YEAR(TODAY()), MONTH(TODAY()), 1))'
da["A4"], da["B4"] = "Total platos de la semana", '=SUMIFS(HISTORIAL!$C$5:$C$44, HISTORIAL!$A$5:$A$44, ">="&TODAY()-WEEKDAY(TODAY())+1, HISTORIAL!$A$5:$A$44, "<="&TODAY()+7-WEEKDAY(TODAY()))'
da["A5"], da["B5"] = "Días registrados", '=COUNTIF(HISTORIAL!$I$5:$I$35, ">0")'
da["A6"], da["B6"] = "Mejor mesero (mes)", '=IFERROR(INDEX(HISTORIAL!$E$5:$E$24, MATCH(MAX(HISTORIAL!$F$5:$F$24), HISTORIAL!$F$5:$F$24, 0)), "sin datos")'
da["A7"], da["B7"] = "Alertas de reposición", '=COUNTIF(REQUISICIÓN!$F$7:$F$35, "⚠️ PEDIR")'
da["A9"], da["B9"] = "Semana analizada", '=HISTORIAL!K60'
da["A10"], da["B10"] = "Insumo más pedido (semana)", '=IF(MAX(HISTORIAL!$L$62:$L$81)=0, "sin datos", IFERROR(INDEX(HISTORIAL!$K$62:$K$81, MATCH(MAX(HISTORIAL!$L$62:$L$81), HISTORIAL!$L$62:$L$81, 0)), "sin datos"))'
da["A11"], da["B11"] = "Veces que se pidió", '=MAX(HISTORIAL!$L$62:$L$81)'
for r in (9, 10, 11):
    da[f"A{r}"].font = NEGRA
    da[f"B{r}"].fill = VERDE
    da[f"B{r}"].font = Font(bold=True, size=12)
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
ho["A2"] = "No alimenta fórmulas. Se reemplaza cada semana. El conteo usa CONFIG + elección diaria en CIERRE."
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

# OOXML exige coma como separador de argumentos
for ws in wb.worksheets:
    for row in ws.iter_rows():
        for cell in row:
            if isinstance(cell.value, str) and cell.value.startswith("="):
                cell.value = cell.value.replace(";", ",")

wb.save(OUT_XLSX)
print("Generado:", OUT_XLSX)

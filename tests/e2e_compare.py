"""E2E: inyecta datos en el ODS, recalcula con LibreOffice y contrasta
cada valor contra tests/oracle.py (matematica independiente)."""
import sys, os, subprocess, time
from datetime import date
from fractions import Fraction

sys.path.insert(0, os.path.dirname(__file__))
from oracle import cierre, fecha_turno, weekly_top, iso_week, alertas

import uno
from com.sun.star.beans import PropertyValue

ODS = os.path.join(os.path.dirname(__file__), "..", "Aula21_Control.ods")
ODS = os.path.abspath(ODS)

def pv(n, v):
    p = PropertyValue(); p.Name = n; p.Value = v; return p

class Calc:
    def __init__(self, port):
        self.proc = subprocess.Popen(["soffice", "--headless", "--norestore", "--invisible",
            f"--accept=socket,host=localhost,port={port};urp;StarOffice.ComponentContext"])
        local = uno.getComponentContext()
        res = local.ServiceManager.createInstanceWithContext("com.sun.star.bridge.UnoUrlResolver", local)
        for _ in range(40):
            try:
                self.ctx = res.resolve(f"uno:socket,host=localhost,port={port};urp;StarOffice.ComponentContext")
                break
            except Exception:
                time.sleep(1)
        else:
            raise RuntimeError("no conecto soffice")
        desk = self.ctx.ServiceManager.createInstanceWithContext("com.sun.star.frame.Desktop", self.ctx)
        self.doc = desk.loadComponentFromURL(uno.systemPathToFileUrl(ODS), "_blank", 0, (pv("Hidden", True),))
    def s(self, name): return self.doc.Sheets.getByName(name)
    def set(self, sh, cell, v):
        c = self.s(sh).getCellRangeByName(cell)
        if isinstance(v, str) and v.startswith("="): c.setFormula(v)
        elif isinstance(v, str): c.setString(v)
        else: c.setValue(v)
    def get(self, sh, cell):
        c = self.s(sh).getCellRangeByName(cell)
        return c.getString() if c.getType().value != "VALUE" else c.getValue()
    def num(self, sh, cell):
        return float(self.get(sh, cell))
    def calc(self): self.doc.calculateAll()
    def close(self):
        self.doc.close(False); self.proc.terminate()

def check(label, got, want):
    ok = got == want
    print(f"{'OK ' if ok else 'FAIL'} {label}: got={got!r} want={want!r}")
    if not ok:
        raise AssertionError(label)

def main():
    c = Calc(2011)
    failures = []

    # ---------- ESCENARIO 1: cierre con madrugada ----------
    try:
        c.set("CIERRE", "B3", "=DATE(2026;11;23)+TIME(2;30;0)")  # 02:30 -> madrugada
        platos = {"María": 12, "Kelly": 7, "Sergio": 5, "lyceth": 0}
        for i, (n, p) in enumerate(platos.items()):
            c.set("CIERRE", f"A{9+i}", n)
            c.set("CIERRE", f"B{9+i}", p)
        c.calc()
        lineas_oracle, total_oracle = cierre(platos)
        check("fecha efectiva (madrugada)", c.get("CIERRE","B4"), "2026-11-22")
        check("total platos", c.num("CIERRE","B27"), float(total_oracle))
        for i, line in enumerate(lineas_oracle):
            check(f"linea {i+1}", c.get("CIERRE", f"C{9+i}"), line)
        wa = c.get("CIERRE","A29")
        for line in lineas_oracle:
            assert line in wa, (line, wa)
        check("whatsapp contiene total", f"{total_oracle} platos 👥" in wa, True)
    except AssertionError as e:
        failures.append(str(e))

    # ---------- ESCENARIO 2: dropdown reacciona a Libre ----------
    try:
        c.set("CONFIG", "C8", "Libre")  # Kelly
        c.calc()
        activos = [c.get("CIERRE", f"K{r}") for r in range(4, 13)]
        check("Kelly fuera del dropdown", "Kelly" in activos, False)
        check("Maria sigue en dropdown", "María" in activos, True)
    except AssertionError as e:
        failures.append(str(e))
    finally:
        c.set("CONFIG", "C8", "Activo")

    # ---------- ESCENARIO 3: requisicion semanal ----------
    try:
        reqs = [
            (7,  "=DATE(2026;11;23)+0.5", 30, 24),
            (8,  "=DATE(2026;11;23)+0.5", 10, 12),
            (9,  "=DATE(2026;11;24)+0.5", 30, 20),
            (10, "=DATE(2026;12;1)+0.5",  10,  5),
        ]
        parsed = []
        for row, fecha, ant, act in reqs:
            c.set("REQUISICIÓN", f"N{row}", fecha)
            c.set("REQUISICIÓN", f"C{row}", ant)
            c.set("REQUISICIÓN", f"D{row}", act)
        c.calc()
        for row, fecha, ant, act in reqs:
            f = date(2026,11,23) if "11;23" in fecha else (date(2026,11,24) if "11;24" in fecha else date(2026,12,1))
            insumo = c.get("REQUISICIÓN", f"A{row}")
            estado = c.get("REQUISICIÓN", f"F{row}")
            parsed.append(dict(fecha=f, insumo=insumo, conteo=act, estado=estado))
        oracle = weekly_top(parsed, iso_week)
        c.set("HISTORIAL", "K60", 48)
        c.calc()
        fila_tom = next(r for r in range(62,82) if c.get("HISTORIAL",f"K{r}")=="Tomates")
        tomates_pedir = c.num("HISTORIAL",f"L{fila_tom}")
        tomates_conteo = c.num("HISTORIAL",f"M{fila_tom}")
        want = oracle[48]["Tomates"]
        check("semana48 Tomames PEDIR", tomates_pedir, want[0])
        check("semana48 Tomates conteo", tomates_conteo, want[1])
        check("KPI mejor mesero req", c.get("DASHBOARD","B10"), "Tomates")
        check("KPI veces", c.num("DASHBOARD","B11"), float(want[0]))
    except AssertionError as e:
        failures.append(str(e))

    # ---------- ESCANEO FINAL DE ERRORES ----------
    errors = []
    for si in range(c.doc.Sheets.Count):
        sh = c.doc.Sheets.getByIndex(si)
        cur = sh.createCursor(); cur.gotoEndOfUsedArea(False)
        for r in range(cur.RangeAddress.EndRow + 1):
            for col in range(cur.RangeAddress.EndColumn + 1):
                cell = sh.getCellByPosition(col, r)
                if cell.getFormula().startswith("=") and cell.getError():
                    errors.append(f"{sh.Name}.{cell.AbsoluteName}={cell.getError()}")
    check("celdas con error", errors, [])

    c.close()
    print("\n" + ("TODAS LAS PRUEBAS PASARON" if not failures else f"FALLOS: {failures}"))
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()

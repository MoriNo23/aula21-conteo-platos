"""Property test: escenarios aleatorios, ODS vs oracle (Fraction exacto)."""
import sys, os, random, subprocess, time
from datetime import date, timedelta
from fractions import Fraction

sys.path.insert(0, os.path.dirname(__file__))
from oracle import cierre, weekly_top, iso_week
from e2e_compare import Calc, check

MESEROS = ["María","lyceth","Sergio","administración","Kelly","Jeremías","jexciel","Yesmar"]
INSUMOS = ["Tomates","Zanahoria","Pepinillo / Pepinos","Pimentón","Lechuga","Perejil","Plátano","Papas","Repollo verde (entero)","Repollo morado (entero)"]

def main():
    c = Calc(2012)
    failures = []
    random.seed(20261123)
    try:
        for esc in range(5):
            # --- cierre aleatorio ---
            platos = {m: random.randint(0, 15) for m in MESEROS}
            hora = random.choice([1,2,4,5,9,15,23])
            c.set("CIERRE","B3", f"=DATE(2026;11;23)+TIME({hora};0;0)")
            for i,m in enumerate(MESEROS):
                c.set("CIERRE",f"A{9+i}",m)
                c.set("CIERRE",f"B{9+i}",platos[m])
            c.calc()
            lineas, total = cierre(platos)
            if c.num("CIERRE","B27") != float(total):
                failures.append(f"esc{esc} total")
            for i,line in enumerate(lineas):
                if c.get("CIERRE",f"Q{9+i}") != line:
                    failures.append(f"esc{esc} linea{i}: {c.get('CIERRE',f'Q{9+i}')!r} != {line!r}")
            wa = c.get("CIERRE","A29")
            if f"{total} platos 👥" not in wa:
                failures.append(f"esc{esc} whatsapp total")
            print(f"esc{esc}: total={total} lineas={len(lineas)} hora={hora} OK")

            # --- requisiciones aleatorias (max 10 filas) ---
            reqs = []
            for i in range(10):
                row = 7+i
                d = date(2026,11,20) + timedelta(days=random.randint(0,15))
                ins = random.choice(INSUMOS)
                idx = INSUMOS.index(ins)+1
                ant = random.randint(0,40)
                act = random.randint(0,40)
                estado = "⚠️ PEDIR" if act < ant else "✅ OK"
                c.set("REQUISICIÓN",f"L{row}",idx)
                c.set("REQUISICIÓN",f"N{row}", f"=DATE({d.year};{d.month};{d.day})+0.5")
                c.set("REQUISICIÓN",f"C{row}",ant)
                c.set("REQUISICIÓN",f"D{row}",act)
                reqs.append(dict(fecha=d, insumo=ins, conteo=act, estado=estado, row=row))
            c.calc()
            oracle = weekly_top(reqs, iso_week)
            # contrastar semana por semana leyendo la tabla del ODS
            for w, data in oracle.items():
                c.set("HISTORIAL","K60",w)
                c.calc()
                for ins, (pedir, conteo) in data.items():
                    fila = next((r for r in range(62,82) if c.get("HISTORIAL",f"K{r}")==ins), None)
                    if fila is None:
                        failures.append(f"esc{esc} semana{w} insumo {ins} no en tabla"); continue
                    gp = c.num("HISTORIAL",f"L{fila}")
                    gc = c.num("HISTORIAL",f"M{fila}")
                    if gp != float(pedir): failures.append(f"esc{esc} s{w} {ins} PEDIR {gp}!={pedir}")
                    if gc != float(conteo): failures.append(f"esc{esc} s{w} {ins} conteo {gc}!={conteo}")
            print(f"esc{esc}: requisiciones={len(reqs)} semanas={sorted(oracle)} OK")
            # limpiar requisiciones para proximo escenario
            for i in range(10):
                row=7+i
                for col in "NCD": c.set("REQUISICIÓN",f"{col}{row}","")
            c.calc()
    finally:
        c.close()
    print("\n" + ("PROPERTY TEST PASO" if not failures else f"FALLOS ({len(failures)}): {failures[:20]}"))
    sys.exit(1 if failures else 0)

if __name__ == "__main__":
    main()

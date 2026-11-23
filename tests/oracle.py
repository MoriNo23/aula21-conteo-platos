"""Oracle independiente: calcula lo que DEBE dar el spreadsheet.

No lee el ODS. Usa datos de prueba explicitos y matematicas exactas
(Fraction) para totales, medallas, weekly top y alertas.
"""
from fractions import Fraction as F
from collections import defaultdict
from datetime import date, timedelta


def medalla(rank):
    return {0: "🥇 ", 1: "🥈 "}.get(rank, "🏅 ")


def cierre(platos_por_mesero):
    """platos_por_mesero: dict nombre->int (solo >0). Devuelve lineas y total."""
    items = sorted(((n, p) for n, p in platos_por_mesero.items() if p > 0),
                   key=lambda x: (-x[1], x[0].lower()))
    lineas = []
    for i, (n, p) in enumerate(items):
        lineas.append(f"{medalla(i)}{n}: {p} {'plato' if p == 1 else 'platos'}")
    total = sum(p for _, p in items)
    return lineas, total


def fecha_turno(hora):
    """Regla madrugada: 0-4:59 -> dia anterior."""
    assert 0 <= hora <= 23
    return -1 if hora < 5 else 0


def weekly_top(requisiciones, week_fn):
    """requisiciones: lista de dict(fecha=date, insumo=str, conteo=int, estado=str).
    Devuelve dict[week] -> dict[insumo] -> (veces PEDIR, suma conteo).
    """
    out = defaultdict(lambda: defaultdict(lambda: [0, 0]))
    for r in requisiciones:
        w = week_fn(r["fecha"])
        out[w][r["insumo"]][0] += 1 if r["estado"] == "⚠️ PEDIR" else 0
        out[w][r["insumo"]][1] += r["conteo"]
    return out


def iso_week(d):
    return d.isocalendar()[1]


def alertas(requisiciones):
    return sum(1 for r in requisiciones if r["estado"] == "⚠️ PEDIR")


if __name__ == "__main__":
    platos = {"María": 12, "Kelly": 7, "Sergio": 5, "lyceth": 0}
    lineas, total = cierre(platos)
    print("lineas:", lineas)
    print("total:", total)
    assert total == 24 and lineas[0].startswith("🥇 María: 12 platos")
    assert fecha_turno(2) == -1 and fecha_turno(6) == 0
    reqs = [
        dict(fecha=date(2026,11,23), insumo="Tomates", conteo=24, estado="⚠️ PEDIR"),
        dict(fecha=date(2026,11,23), insumo="Zanahoria", conteo=12, estado="✅ OK"),
        dict(fecha=date(2026,11,24), insumo="Tomates", conteo=20, estado="⚠️ PEDIR"),
        dict(fecha=date(2026,12,1), insumo="Zanahoria", conteo=5, estado="⚠️ PEDIR"),
    ]
    wt = weekly_top(reqs, iso_week)
    w48 = wt[48]["Tomates"]
    assert w48 == [2, 44], w48
    print("semana48 Tomates:", w48)
    print("OK oracle")

"""Oracle matemático del cierre de la app Android.

Valida las reglas con paquetes de Python (numpy para el orden, sympy/Fraction
para el total exacto) y, si se le pasa un archivo, compara el texto generado
por la app contra el esperado.

Uso:
    python3 tests/test_app_math.py
    python3 tests/test_app_math.py /tmp/opencode/app-report.txt
"""
import sys
from datetime import date, datetime, timedelta
from fractions import Fraction
from pathlib import Path

import numpy as np
from sympy import Integer

MUESTRA = {
    "María": 11,
    "lyceth": 9,
    "Sergio": 6,
    "administración": 5,
    "Kelly": 4,
    "Jeremías": 2,
    "jexciel": 1,
}
DIA = ["lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"]
MES = [
    "", "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
]


def fecha_efectiva(real: datetime) -> date:
    """0:00-4:59 pertenece al turno anterior."""
    return (real.date() - timedelta(days=1)) if real.hour < 5 else real.date()


def ordenar(platos: dict[str, int]) -> list[tuple[str, int]]:
    """Mayor a menor platos; empate por nombre en minúsculas (numpy.lexsort)."""
    items = [(n, p) for n, p in platos.items() if p > 0]
    if not items:
        return []
    nombres = np.array([n for n, _ in items], dtype=object)
    valores = np.array([p for _, p in items], dtype=np.int64)
    claves = np.array([n.lower() for n, _ in items], dtype=object)
    idx = np.lexsort((claves, -valores))
    return [(str(nombres[i]), int(valores[i])) for i in idx]


def medalla(puesto: int) -> str:
    return {0: "🥇", 1: "🥈", 2: "🥉"}.get(puesto, "🏅")


def total_exacto(platos: dict[str, int]) -> int:
    """Suma sin deriva de coma flotante: Fraction -> sympy.Integer."""
    total = sum(Fraction(p) for p in platos.values())
    assert total.denominator == 1
    return int(Integer(total.numerator))


def texto_cierre(real: datetime, platos: dict[str, int]) -> str:
    fecha = fecha_efectiva(real)
    lineas = [
        f"{medalla(i)} {nombre} : {platos} "
        f"{'plato' if platos == 1 else 'platos'}"
        for i, (nombre, platos) in enumerate(ordenar(platos))
    ]
    fecha_texto = (
        f"{DIA[fecha.weekday()]} {fecha.day}, de {MES[fecha.month]} de {fecha.year}"
    )
    return "\n".join([
        "📊 REPORTE DE CIERRE — AULA 21",
        f"🗓️ FECHA: {fecha_texto}",
        f"Venta total del día: {total_exacto(platos)} platos 👥",
        "CONTEO FINAL DE PLATOS VENDIDOS",
        *lineas,
    ])


def main() -> None:
    # Regla de madrugada en los bordes exactos.
    assert fecha_efectiva(datetime(2026, 11, 23, 0, 0)) == date(2026, 11, 22)
    assert fecha_efectiva(datetime(2026, 11, 23, 4, 59)) == date(2026, 11, 22)
    assert fecha_efectiva(datetime(2026, 11, 23, 5, 0)) == date(2026, 11, 23)

    # Empate: mismo platos, gana el nombre en minúsculas (alpha antes que zeta).
    assert ordenar({"zeta": 5, "alpha": 5, "mid": 3}) == [
        ("alpha", 5), ("zeta", 5), ("mid", 3),
    ]
    assert medalla(0) == "🥇" and medalla(1) == "🥈" and medalla(2) == "🥉" and medalla(3) == "🏅"
    assert total_exacto(MUESTRA) == 38

    esperado = texto_cierre(datetime(2026, 11, 23, 2, 30), MUESTRA)
    print(esperado)

    if len(sys.argv) > 1:
        real = Path(sys.argv[1]).read_text(encoding="utf-8").strip()
        assert real == esperado, (
            "El texto de la app no coincide con el oracle.\n"
            f"APP:\n{real}\nESPERADO:\n{esperado}"
        )
        print("\nAPP_OK: el texto de la app coincide con el oracle")
    print("\nMATH_OK")


if __name__ == "__main__":
    main()

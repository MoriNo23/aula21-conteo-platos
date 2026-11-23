# aula21 — Productividad y Automatizaciones

Control operativo de **Aula 21 Resto Bar (Puerto Ordaz)**.

## Archivos

| Archivo | Para qué |
|---------|----------|
| `Aula21_Control.ods` | **Planilla principal** — formato LibreOffice / Collabora Office (Android) |
| `Aula21_Control.xlsx` | Mismo contenido en Excel/Google Sheets |
| `scripts/generate_sheet.py` | Generador de ambos archivos (openpyxl + conversión LibreOffice) |

## App para Android

No hay app oficial de LibreOffice que edite en Android. LibreOffice recomienda
**Collabora Office** (Google Play, 4.5★, 18K opiniones, gratis, mismo motor):
https://play.google.com/store/apps/details?id=com.collabora.libreoffice

El viejo "LibreOffice Viewer" solo lee, no edita.

## Pestañas

| Pestaña | Quién edita | Para qué |
|---------|-------------|----------|
| `CONFIG` | Tú (poco) | Altas/bajas de personal y catálogo. Estado: Activo / Libre / Inactivo |
| `CIERRE` | Tú (cada turno) | Elegir meseros + platos → WhatsApp + vuelca a HISTORIAL |
| `REQUISICIÓN` | Tú (chef pide) | Elegir área + conteos → WhatsApp + vuelca a HISTORIAL |
| `HISTORIAL` | Nadie (fórmulas) | Registro automático + resúmenes por mesero/día |
| `DASHBOARD` | Nadie (fórmulas) | Total mes/semana, mejor mesero, alertas |
| `HORARIO (solo referencia)` | Otro chef | Se reemplaza cada semana. NO alimenta fórmulas |

## Reglas

- **Madrugada**: cierre 00:00–04:59 → fecha efectiva = día anterior.
- **Nombres canónicos** = los de comandas (`lyceth`, `Kelly`, `jexciel`...). Alias del otro chef (`Liseth`, `Kely`, `Jegciel`) en columna D de CONFIG.
- **Libre/Inactivo**: no aparece en cierre, conserva historial.
- Sin FILTER/SORT/TEXTJOIN: se usan INDEX/MATCH/COUNTIF/SUMIF (compatibles con LibreOffice, Collabora, Google Sheets y Excel).

## Regenerar

```bash
python3 -m venv /tmp/xlvenv && /tmp/xlvenv/bin/pip install openpyxl
/tmp/xlvenv/bin/python3 scripts/generate_sheet.py
libreoffice --headless --convert-to ods --outdir . Aula21_Control.xlsx
```

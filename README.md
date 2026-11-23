# aula21 — Productividad y Automatizaciones

Repo para el control operativo de **Aula 21 Resto Bar (Puerto Ordaz)**.

## Archivos

| Archivo | Qué es |
|---------|--------|
| `Aula21_Control_Sheets.xlsx` | Planilla maestra para importar a **Google Sheets** (funciona en Android, sin macros) |
| `scripts/generate_sheet.py` | Generador de la planilla (openpyxl). Editar aquí y regenerar si cambia la estructura |

## Pestañas de la planilla

| Pestaña | Quién edita | Para qué |
|---------|-------------|----------|
| `CONFIG` | Tú (poco) | Alta/baja de personas y catálogo de insumos. Columna `Estado`: Activo / Libre / Inactivo |
| `CIERRE` | Tú (cada turno) | Elegir meseros del día + platos → texto WhatsApp + vuelca a HISTORIAL |
| `REQUISICIÓN` | Tú (cuando el chef pide) | Elegir área + conteos → texto WhatsApp + vuelca a HISTORIAL |
| `HISTORIAL` | Nadie (fórmulas) | Registro automático + resúmenes por mesero y por día |
| `DASHBOARD` | Nadie (fórmulas) | Total mes, total semana, mejor mesero, alertas |
| `HORARIO (solo referencia)` | Otro chef | Se reemplaza cada semana. NO alimenta fórmulas |

## Reglas operativas

- **Madrugada**: si cierras entre 00:00 y 04:59, la fecha efectiva es el día anterior.
- **Nombres**: los canónicos son los de las comandas (`María`, `lyceth`, `Sergio`, `administración`, `Kelly`, `Jeremías`, `jexciel`). Los del horario del otro chef (`Kely`, `Liseth`, `Jegciel`) se guardan como alias en CONFIG para no partir el historial.
- **Estado `Libre`**: la persona no aparece en el cierre de hoy, pero conserva su historial.
- **Estado `Inactivo`**: no aparece más, pero conserva su historial.
- **WhatsApp**: solo se copia la celda verde de CIERRE o REQUISICIÓN.

## Uso

1. Subir `Aula21_Control_Sheets.xlsx` a Google Drive.
2. Abrir con Google Sheets → se recalculan las fórmulas.
3. En el celu: editar amarillo → copiar verde → pegar en WhatsApp.

## Regenerar la planilla

```bash
python3 -m venv /tmp/xlvenv
/tmp/xlvenv/bin/pip install openpyxl
/tmp/xlvenv/bin/python3 scripts/generate_sheet.py
```

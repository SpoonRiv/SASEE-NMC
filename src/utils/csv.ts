export type CsvCell = string | number | boolean | null | undefined

function escapedCsvCell(value: CsvCell) {
  let text = String(value ?? '')
  if (typeof value === 'string' && /^[=+\-@]/.test(text)) {
    text = `'${text}`
  }
  return `"${text.replace(/"/g, '""')}"`
}

export function excelText(value: string | number | null | undefined) {
  return String(value ?? '')
}

export function serializeCsv(rows: CsvCell[][]) {
  const columnCount = rows.reduce((maximum, row) => Math.max(maximum, row.length), 0)
  return `\uFEFF${rows.map((row) => [
    ...row,
    ...Array<CsvCell>(columnCount - row.length).fill(''),
  ].map(escapedCsvCell).join(',')).join('\r\n')}`
}

export function downloadCsv(filename: string, rows: CsvCell[][]) {
  downloadBlob(filename, new Blob([serializeCsv(rows)], { type: 'text/csv;charset=utf-8' }))
}

export async function downloadWorkbook(filename: string, sheets: Array<{ name: string; rows: CsvCell[][] }>) {
  const XLSX = await import('xlsx')
  const workbook = XLSX.utils.book_new()
  sheets.forEach(({ name, rows }) => {
    const worksheet = XLSX.utils.aoa_to_sheet(rows)
    const columnCount = rows.reduce((maximum, row) => Math.max(maximum, row.length), 0)
    worksheet['!cols'] = Array.from({ length: columnCount }, (_, index) => ({
      wch: Math.min(Math.max(...rows.map((row) => String(row[index] ?? '').length), 10) + 2, 36),
    }))
    XLSX.utils.book_append_sheet(workbook, worksheet, name)
  })
  XLSX.writeFile(workbook, filename, { compression: true })
}

export const downloadXlsx = downloadWorkbook

export function downloadBlob(filename: string, blob: Blob) {
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.hidden = true
  document.body.append(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 0)
}

export function localDateKey(date = new Date()) {
  const localDate = new Date(date.getTime() - date.getTimezoneOffset() * 60_000)
  return localDate.toISOString().slice(0, 10)
}

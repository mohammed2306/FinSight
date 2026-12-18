// One pass through n rows with bounded field lengths. O(n) time and output space.
export function filterCompanies(rows, query, sector) {
  const term = query.trim().toLowerCase();
  return rows.filter(
    (row) =>
      (!sector || row.industry === sector) &&
      [row.name, row.symbol].some((field) =>
        field.toLowerCase().includes(term),
      ),
  );
}

import type { LocationQuery } from 'vue-router';

export const searchSortOptions = [
  { value: '', label: '默认排序' },
  { value: '1:desc', label: '热度优先' },
  { value: '2:desc', label: '购买量优先' },
  { value: '3:desc', label: '发布时间由新到旧' },
  { value: '3:asc', label: '发布时间由旧到新' },
] as const;

export function positiveSearchId(value: unknown): number | undefined {
  if (typeof value !== 'string' || !/^[1-9]\d*$/.test(value)) return;
  const id = Number(value);
  return Number.isSafeInteger(id) ? id : undefined;
}

export function readSearchFilters(query: LocationQuery) {
  const category1Id = positiveSearchId(query.category);
  const category2Id = category1Id ? positiveSearchId(query.category2) : undefined;
  const category3Id = category2Id ? positiveSearchId(query.category3) : undefined;
  const order = searchSortOptions.some(item => item.value === query.order) ? String(query.order) : '';
  const values = Array.isArray(query.attribute) ? query.attribute : [query.attribute];
  const attributes = new Map<number, string>();
  if (category1Id) {
    for (const value of values) {
      if (typeof value !== 'string') continue;
      const pair = value.split(':');
      if (pair.length !== 2) continue;
      const attribute = positiveSearchId(pair[0]);
      const option = positiveSearchId(pair[1]);
      if (attribute && option) attributes.set(attribute, `${attribute}:${option}`);
    }
  }
  return { category1Id, category2Id, category3Id, order, attributeList: [...attributes.values()] };
}

export function orderCollection<T>(records: readonly T[], sort: string, title: (item: T) => string, options: { creator?: (item: T) => string; time?: (item: T) => number } = {}) {
  const result = [...records];
  const compare = (left: string, right: string) => left.localeCompare(right, 'zh-CN', { numeric: true, sensitivity: 'base' });
  if (sort === 'reverse') return result.reverse();
  if (sort === 'title-asc' || sort === 'title-desc') result.sort((left, right) => compare(title(left), title(right)) * (sort === 'title-desc' ? -1 : 1));
  else if (sort === 'creator-asc' && options.creator) result.sort((left, right) => compare(options.creator!(left), options.creator!(right)) || compare(title(left), title(right)));
  else if ((sort === 'recent' || sort === 'oldest') && options.time) result.sort((left, right) => {
    const leftTime = options.time!(left);
    const rightTime = options.time!(right);
    return ((Number.isFinite(leftTime) ? leftTime : 0) - (Number.isFinite(rightTime) ? rightTime : 0)) * (sort === 'recent' ? -1 : 1);
  });
  return result;
}

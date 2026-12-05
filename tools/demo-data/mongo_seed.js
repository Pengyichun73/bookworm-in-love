const target = db.getSiblingDB('tingshu');
const groups = JSON.parse(cat('/tmp/bookworm-demo-payload.json'));
const previous = JSON.parse(cat('/tmp/bookworm-demo-previous.json'));
let total = 0;
for (const name of Object.keys(groups)) {
  if (!/^(userSubscribe|userCollect|userListenProcess|comment)_\d{1,2}$/.test(name)) throw new Error('Unexpected collection');
  const rows = groups[name];
  const retained = {};
  for (const row of rows) retained[row._id] = true;
  const obsolete = (previous[name] || []).filter(row => !retained[row._id]).map(row => row._id);
  for (let offset = 0; offset < obsolete.length; offset += 400) {
    target.getCollection(name).deleteMany({ _id: { $in: obsolete.slice(offset, offset + 400) } });
  }
  for (const row of rows) {
    for (const key of ['userId', 'albumId', 'trackId']) {
      if (row[key] !== undefined) row[key] = NumberLong(String(row[key]));
    }
    for (const key of ['createTime', 'updateTime']) {
      if (row[key]) row[key] = new Date(row[key]);
    }
    if (row.breakSecond !== undefined) row.breakSecond = NumberDecimal(String(row.breakSecond));
  }
  for (let offset = 0; offset < rows.length; offset += 400) {
    target.getCollection(name).bulkWrite(rows.slice(offset, offset + 400).map(row => ({
      replaceOne: { filter: { _id: row._id }, replacement: row, upsert: true },
    })), { ordered: true });
  }
  const key = name.indexOf('comment_') === 0 ? 'albumId' : 'userId';
  const index = {};
  index[key] = 1;
  index[name.indexOf('userListenProcess_') === 0 ? 'updateTime' : 'createTime'] = -1;
  target.getCollection(name).createIndex(index);
  const actual = target.getCollection(name).count({ _id: { $in: rows.map(row => row._id) } });
  if (actual !== rows.length) throw new Error('Collection count differs from import manifest: ' + name);
  total += actual;
}
for (const name of Object.keys(previous)) {
  if (groups[name]) continue;
  if (!/^(userSubscribe|userCollect|userListenProcess|comment)_\d{1,2}$/.test(name)) throw new Error('Unexpected previous collection');
  const obsolete = previous[name].map(row => row._id);
  for (let offset = 0; offset < obsolete.length; offset += 400) {
    target.getCollection(name).deleteMany({ _id: { $in: obsolete.slice(offset, offset + 400) } });
  }
}
print(JSON.stringify({ collections: Object.keys(groups).length, records: total }));

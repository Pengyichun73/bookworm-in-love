const payload = JSON.parse(cat('/tmp/bookworm-demo-payload.json'));
const owners = {};
for (const name of Object.keys(payload)) {
  for (const row of payload[name]) owners[String(row.userId)] = true;
}
const identities = Object.keys(owners).map(identity => NumberLong(identity));
const target = db.getSiblingDB('tingshu');
const totals = {};
for (const name of target.getCollectionNames()) {
  if (!/^(userSubscribe|userCollect|userListenProcess|comment)_\d{1,2}$/.test(name)) continue;
  const kind = name.substring(0, name.lastIndexOf('_'));
  totals[kind] = (totals[kind] || 0) + target.getCollection(name).count({ userId: { $in: identities } });
}
print(JSON.stringify(totals));

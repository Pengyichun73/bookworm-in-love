import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { callTool, discoverTools } from './managed-hub.mjs';

const hostnames = ['listen.takagihub.online', 'listen-api.takagihub.online'];
const hostExpression = `http.host in {${hostnames.map(hostname => JSON.stringify(hostname)).join(' ')}}`;

export async function hardenCloudflare(cloud, zoneId, runtime) {
  const rulesets = await cloud({ method: 'GET', path: `/zones/${zoneId}/rulesets` });
  const records = await cloud({ method: 'GET', path: `/zones/${zoneId}/dns_records`, query: { per_page: 100 } });
  const minimumTls = await cloud({ method: 'GET', path: `/zones/${zoneId}/settings/min_tls_version` });
  const phases = ['http_request_dynamic_redirect', 'http_request_cache_settings'];
  const previousRules = {};
  const phaseEntries = {};
  for (const phase of phases) {
    const entry = rulesets.find(ruleset => ruleset.kind === 'zone' && ruleset.phase === phase);
    phaseEntries[phase] = entry;
    previousRules[phase] = entry
      ? (await cloud({ method: 'GET', path: `/zones/${zoneId}/rulesets/${entry.id}` })).rules || [] : [];
  }
  const savedAt = new Date().toISOString();
  await fs.writeFile(path.join(runtime, 'snapshots', `hardening-${savedAt.replace(/[:.]/g, '-')}.json`), JSON.stringify({ savedAt, minimumTls, records, previousRules }, null, 2));
  const report = { at: savedAt, protectedHostnames: hostnames, minimumTls: minimumTls.value, updatedRules: [], skipped: [] };
  const otherProxied = records.filter(record => record.proxied && !hostnames.includes(record.name));
  if (['1.0', '1.1'].includes(minimumTls.value)) {
    if (otherProxied.length) {
      report.skipped.push('Zone minimum TLS unchanged because other proxied projects exist');
    } else {
      const updated = await cloud({ method: 'PATCH', path: `/zones/${zoneId}/settings/min_tls_version`, body: { value: '1.2' } });
      report.minimumTls = updated.value;
    }
  }
  const desired = [
    {
      phase: phases[0],
      rule: {
        ref: 'bookworm_https_redirect', description: 'Bookworm HTTPS with certificate validation exception', enabled: true,
        expression: `(${hostExpression} and not ssl and not starts_with(http.request.uri.path, "/.well-known/acme-challenge/"))`,
        action: 'redirect', action_parameters: { from_value: {
          status_code: 308, target_url: { expression: 'concat("https://", http.host, http.request.uri.path)' }, preserve_query_string: true,
        } },
      },
    },
    {
      phase: phases[1],
      rule: {
        ref: 'bookworm_private_cache_bypass', description: 'Do not cache Bookworm protected pages or origin responses', enabled: true,
        expression: `(${hostExpression})`, action: 'set_cache_settings', action_parameters: { cache: false },
      },
    },
  ];
  for (const { phase, rule } of desired) {
    const existing = previousRules[phase];
    const own = existing.find(item => item.ref === rule.ref);
    if (!own || own.enabled !== true || own.expression !== rule.expression || own.action !== rule.action
      || JSON.stringify(own.action_parameters) !== JSON.stringify(rule.action_parameters)) {
      const rules = existing.map(item => item.ref === rule.ref ? { ...rule, id: item.id } : item);
      if (!own) rules.push(rule);
      if (phaseEntries[phase]) {
        await cloud({ method: 'PUT', path: `/zones/${zoneId}/rulesets/${phaseEntries[phase].id}`, body: { rules } });
      } else {
        await cloud({ method: 'POST', path: `/zones/${zoneId}/rulesets`, body: { name: `Bookworm ${phase}`, kind: 'zone', phase, rules } });
      }
    }
    const effective = await cloud({ method: 'GET', path: `/zones/${zoneId}/rulesets/phases/${phase}/entrypoint` });
    const saved = effective.rules.find(item => item.ref === rule.ref);
    if (!saved?.enabled || saved.expression !== rule.expression || saved.action !== rule.action) throw new Error(`Hardening readback mismatch: ${rule.ref}`);
    report.updatedRules.push({ id: saved.id, ref: saved.ref, phase, enabled: saved.enabled, expression: saved.expression, actionParameters: saved.action_parameters });
  }
  await fs.writeFile(path.join(runtime, 'hardening.json'), JSON.stringify(report, null, 2));
  return report;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..');
  const runtime = path.join(root, 'frontend/.design/cloud-deployment/public-access');
  const zone = JSON.parse(await fs.readFile(path.join(runtime, 'zone.json'), 'utf8'));
  const tools = await discoverTools();
  const matches = tools.filter(tool => tool.name === 'cloudflare-api__execute');
  if (matches.length !== 1) throw new Error('Configured Cloudflare API tool is unavailable');
  const cloud = async options => {
    const response = await callTool(matches[0].name, { account_id: zone.account.id, code: `async()=>cloudflare.request(${JSON.stringify(options)})` });
    if (!response.success) throw new Error('Cloudflare hardening request failed');
    return response.result;
  };
  const report = await hardenCloudflare(cloud, zone.id, runtime);
  console.log(JSON.stringify({ minimumTls: report.minimumTls, rules: report.updatedRules.map(rule => rule.ref), skipped: report.skipped }));
}

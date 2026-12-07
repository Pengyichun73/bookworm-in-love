import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash, randomBytes } from 'node:crypto';
import { callTool, discoverTools } from './managed-hub.mjs';
import { hardenCloudflare } from './hardening.mjs';

const directory = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(directory, '../../..');
const runtime = path.join(root, 'frontend/.design/cloud-deployment/public-access');
const teamId = 'team_PBtBzaDl8GJ8IZcgHn1WjXIp';
const projectId = 'prj_ICqeNRzQPieywui5qjFpdCycItEk';
const workerName = 'bookworm-access-gateway';
const read = async name => JSON.parse(await fs.readFile(path.join(runtime, name), 'utf8'));
const save = async (name, value) => {
  const target = path.join(runtime, name);
  const temporary = `${target}.tmp`;
  await fs.writeFile(temporary, JSON.stringify(value, null, 2));
  await fs.rename(temporary, target);
};
const tools = await discoverTools();
function toolName(suffix) {
  const matches = tools.filter(tool => tool.name === suffix || tool.name.endsWith(`__${suffix}`));
  if (matches.length !== 1) throw new Error(`Managed tool is unavailable or ambiguous: ${suffix}`);
  return matches[0].name;
}
const zone = await read('zone.json');
const accountId = zone.account.id;
async function cloud(options) {
  const response = await callTool(toolName('cloudflare-api__execute'), {
    account_id: accountId,
    code: `async()=>cloudflare.request(${JSON.stringify(options)})`,
  });
  if (!response.success) throw new Error(`Cloudflare operation did not succeed: ${options.method} ${options.path}`);
  return response.result;
}
async function vercel(name, args) {
  const response = await callTool(toolName(`vercel__${name}`), { teamId, ...args });
  const payload = response.result || response;
  return payload.deployment || payload;
}
const currentZone = await cloud({ method: 'GET', path: `/zones/${zone.id}` });
if (currentZone.status !== 'active') {
  throw new Error(`Zone is ${currentZone.status}. Set registrar NS to ${currentZone.name_servers.join(', ')} first. No production settings were changed.`);
}
await hardenCloudflare(cloud, zone.id, runtime);
const manifest = { ready: false, zoneId: zone.id, zoneStatus: currentZone.status, updatedAt: new Date().toISOString() };
await save('deployment.json', manifest);
const identity = await read('snapshots/cloudflare-identity.json');
const organization = await cloud({ method: 'GET', path: `/accounts/${accountId}/access/organizations` });
const idps = await cloud({ method: 'GET', path: `/accounts/${accountId}/access/identity_providers` });
const otp = idps.find(idp => idp.type === 'onetimepin');
if (!otp || !identity.email || !identity.email.includes('@')) throw new Error('Confirmed owner identity or OTP provider is missing');
const serviceToken = await read('service-token.json');
const applications = await cloud({ method: 'GET', path: `/accounts/${accountId}/access/apps` });
async function ensureApp(body) {
  const existing = applications.find(app => app.domain === body.domain);
  if (existing) {
    if (existing.name !== body.name) throw new Error(`Another Access application owns ${body.domain}`);
    return cloud({ method: 'PUT', path: `/accounts/${accountId}/access/apps/${existing.id}`, body });
  }
  return cloud({ method: 'POST', path: `/accounts/${accountId}/access/apps`, body });
}
const website = await ensureApp({
  name: 'Bookworm invited website', type: 'self_hosted', domain: 'listen.takagihub.online',
  destinations: [{ type: 'public', uri: 'listen.takagihub.online', overrides: [
    { behavior: 'public', path_pattern: '/.well-known/acme-challenge/*' },
    { behavior: 'public', path_pattern: '/.well-known/vercel/*' },
  ] }],
  session_duration: '24h', allowed_idps: [otp.id], auto_redirect_to_identity: true,
  policies: [{ name: 'Owner only', decision: 'allow', include: [{ email: { email: identity.email } }] }],
});
const origin = await ensureApp({
  name: 'Bookworm private origin', type: 'self_hosted', domain: 'listen-api.takagihub.online',
  app_launcher_visible: false, service_auth_401_redirect: true,
  policies: [{ name: 'Only gateway service token', decision: 'non_identity', include: [{ service_token: { token_id: serviceToken.id } }] }],
});
await save('access-apps.json', [website, origin]);
const tunnel = await read('tunnel.json');
await cloud({
  method: 'PUT', path: `/accounts/${accountId}/cfd_tunnel/${tunnel.id}/configurations`,
  body: { config: { ingress: [
    { hostname: 'listen-api.takagihub.online', path: '^/(api/|media/tingshu/)', service: 'http://127.0.0.1:18750',
      originRequest: { access: { required: true, teamName: organization.auth_domain.split('.')[0], audTag: [origin.aud] } } },
    { service: 'http_status:404' },
  ] } },
});
let secrets;
try { secrets = await read('origin-secrets.json'); } catch (error) {
  if (error.code !== 'ENOENT') throw error;
  secrets = { vercelOriginKey: randomBytes(32).toString('hex') };
  await save('origin-secrets.json', secrets);
}
const modules = await Promise.all(['worker.mjs', 'routes.mjs', 'access.mjs', 'cache-policy.mjs'].map(async name => ({ name, content: await fs.readFile(path.join(directory, name), 'utf8') })));
const metadata = {
  main_module: 'worker.mjs', compatibility_date: '2026-12-04', observability: { enabled: false },
  bindings: [
    { name: 'ORIGIN_CLIENT_ID', type: 'secret_text', text: serviceToken.client_id },
    { name: 'ORIGIN_CLIENT_SECRET', type: 'secret_text', text: serviceToken.client_secret },
    { name: 'VERCEL_ORIGIN_KEY', type: 'secret_text', text: secrets.vercelOriginKey },
    { name: 'ACCESS_TEAM_DOMAIN', type: 'plain_text', text: `https://${organization.auth_domain}` },
    { name: 'ACCESS_AUDIENCE', type: 'plain_text', text: website.aud },
  ],
};
await callTool(toolName('cloudflare-api__execute'), {
  account_id: accountId,
  code: `async()=>{const form=new FormData();form.append('metadata',new Blob([${JSON.stringify(JSON.stringify(metadata))}],{type:'application/json'}));for(const module of ${JSON.stringify(modules)})form.append(module.name,new Blob([module.content],{type:'application/javascript+module'}),module.name);return cloudflare.request({method:'PUT',path:'/accounts/${accountId}/workers/scripts/${workerName}',body:form});}`,
});
await cloud({ method: 'POST', path: `/accounts/${accountId}/workers/scripts/${workerName}/subdomain`, body: { enabled: false, previews_enabled: false } });
const firewallResponse = await vercel('get_firewall_config', { projectId, configVersion: 'active' });
const firewall = firewallResponse.active?.rules ? firewallResponse.active : firewallResponse;
const guardName = 'Bookworm trusted gateway only';
if ((firewall.rules || []).some(rule => rule.name === guardName)) {
  const existing = firewall.rules.find(rule => rule.name === guardName);
  if (!existing.active || !JSON.stringify(existing).includes(secrets.vercelOriginKey)) throw new Error('Existing origin guard needs explicit reconciliation; no rule was duplicated');
} else {
  const validationPath = '^/\\.well-known/(acme-challenge|vercel)/[a-zA-Z0-9._/-]+$';
  const conditionGroup = [];
  for (const header of [
    { type: 'header', key: ['x', 'bookworm', 'origin', 'key'].join('-'), op: 'nex' },
    { type: 'header', key: ['x', 'bookworm', 'origin', 'key'].join('-'), op: 'neq', value: secrets.vercelOriginKey },
  ]) {
    conditionGroup.push({ conditions: [header, { type: 'path', op: 're', value: validationPath, neg: true }] });
    conditionGroup.push({ conditions: [header, { type: 'method', op: 'ninc', value: ['GET', 'HEAD'] }] });
  }
  await vercel('update_firewall_config', { projectId, requestBody: { action: 'rules.insert', value: {
    name: guardName, active: true,
    conditionGroup, action: { mitigate: { action: 'deny' } },
  } } });
}
const effectiveFirewallResponse = await vercel('get_firewall_config', { projectId, configVersion: 'active' });
const effectiveFirewall = effectiveFirewallResponse.active?.rules ? effectiveFirewallResponse.active : effectiveFirewallResponse;
if (!(effectiveFirewall.rules || []).some(rule => rule.name === guardName && rule.active)) {
  throw new Error('Vercel origin guard is not active; publish the saved firewall change before continuing');
}
const direct = await fetch('https://bookworm-in-love-web.vercel.app/', { redirect: 'manual' });
if (direct.status !== 403) throw new Error('Vercel direct-origin rejection was not confirmed');
const trusted = await fetch('https://bookworm-in-love-web.vercel.app/', { headers: { 'X-Bookworm-Origin-Key': secrets.vercelOriginKey }, redirect: 'manual' });
if (!trusted.ok) throw new Error('Vercel trusted-origin positive control failed');
const productionVariables = Object.fromEntries((await fs.readFile(path.join(directory, 'production.env'), 'utf8')).trim().split(/\r?\n/).map(line => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]));
await vercel('create_project_env', { idOrName: projectId, upsert: 'true', requestBody: Object.entries(productionVariables).map(([key, value]) => ({ key, value, type: 'plain', target: ['production'] })) });
const sourceFiles = [];
async function collect(folder, relative = '') {
  for (const entry of await fs.readdir(folder, { withFileTypes: true })) {
    const current = path.posix.join(relative, entry.name);
    if (entry.isSymbolicLink()) throw new Error('Symlink in frontend upload set');
    if (entry.isDirectory()) await collect(path.join(folder, entry.name), current);
    else sourceFiles.push({ file: `frontend/${current}`, data: (await fs.readFile(path.join(folder, entry.name))).toString('base64'), encoding: 'base64' });
  }
}
await collect(path.join(root, 'frontend/src'), 'src');
await collect(path.join(root, 'frontend/public'), 'public');
for (const name of ['package.json', 'package-lock.json', 'index.html', 'tsconfig.json', 'vite.config.ts', 'vercel.json']) {
  sourceFiles.push({ file: `frontend/${name}`, data: await fs.readFile(path.join(root, 'frontend', name), 'utf8'), encoding: 'utf-8' });
}
sourceFiles.push({ file: 'frontend/.env.production', data: await fs.readFile(path.join(directory, 'production.env'), 'utf8'), encoding: 'utf-8' });
let deployment;
const projectSettings = { rootDirectory: 'frontend', framework: 'vite', nodeVersion: '24.x', installCommand: 'npm ci', buildCommand: 'npm run build', outputDirectory: 'dist' };
sourceFiles.sort((left, right) => left.file.localeCompare(right.file));
const sourceFingerprint = createHash('sha256').update(JSON.stringify({ sourceFiles, projectSettings, productionVariables })).digest('hex');
try { deployment = await read('pending-vercel-deployment.json'); } catch (error) { if (error.code !== 'ENOENT') throw error; }
if (deployment?.deployment) deployment = { ...deployment.deployment, sourceFingerprint: deployment.sourceFingerprint };
if (deployment && deployment.sourceFingerprint !== sourceFingerprint) {
  await save('superseded-vercel-deployment.json', deployment);
  await fs.unlink(path.join(runtime, 'pending-vercel-deployment.json'));
  deployment = undefined;
}
if (!deployment) {
  try {
    const completed = await read('completed-vercel-deployment.json');
    if (completed.sourceFingerprint === sourceFingerprint) deployment = completed;
  } catch (error) { if (error.code !== 'ENOENT') throw error; }
}
if (!deployment?.id) {
  deployment = await vercel('create_deployment', { requestBody: {
    name: 'bookworm-in-love-web', project: projectId, target: 'production', files: sourceFiles,
    projectSettings,
    meta: { source: 'bookworm-current-local-source', sourceFingerprint, accessGateway: workerName },
  } });
  deployment.sourceFingerprint = sourceFingerprint;
  await save('pending-vercel-deployment.json', deployment);
}
const deadline = Date.now() + 600000;
while (true) {
  deployment = await vercel('get_deployment', { idOrUrl: deployment.id });
  if (deployment.readyState === 'READY') break;
  if (['ERROR', 'CANCELED'].includes(deployment.readyState)) {
    await save('failed-vercel-deployment.json', { id: deployment.id, sourceFingerprint, readyState: deployment.readyState });
    await fs.unlink(path.join(runtime, 'pending-vercel-deployment.json')).catch(error => { if (error.code !== 'ENOENT') throw error; });
    throw new Error(`Deployment failed: ${deployment.id}; the failed checkpoint was archived`);
  }
  if (Date.now() > deadline) throw new Error(`Deployment did not reach READY: ${deployment.id}`);
  await new Promise(resolve => setTimeout(resolve, 5000));
}
await save('completed-vercel-deployment.json', { id: deployment.id, url: deployment.url, sourceFingerprint, readyState: deployment.readyState });
await fs.unlink(path.join(runtime, 'pending-vercel-deployment.json')).catch(error => { if (error.code !== 'ENOENT') throw error; });
const dns = await cloud({ method: 'GET', path: `/zones/${zone.id}/dns_records`, query: { per_page: 100 } });
for (const record of [
  { type: 'CNAME', name: 'listen-api.takagihub.online', content: `${tunnel.id}.cfargotunnel.com`, proxied: true, ttl: 1 },
  { type: 'CNAME', name: 'listen.takagihub.online', content: '0042f9da210f014c.vercel-dns-017.com', proxied: true, ttl: 1 },
]) {
  const existing = dns.find(item => item.name === record.name);
  await cloud({ method: existing ? 'PUT' : 'POST', path: `/zones/${zone.id}/dns_records${existing ? '/' + existing.id : ''}`, body: record });
}
await cloud({ method: 'PATCH', path: `/zones/${zone.id}/settings/ssl`, body: { value: 'strict' } });
const rulesets = await cloud({ method: 'GET', path: `/zones/${zone.id}/rulesets` });
const freeManagedRuleset = rulesets.find(item => item.name === 'Cloudflare Managed Free Ruleset' && item.kind === 'managed');
if (!freeManagedRuleset) throw new Error('The free managed WAF ruleset was not available; no paid ruleset was selected');
const managedEntry = rulesets.find(item => item.phase === 'http_request_firewall_managed' && item.kind === 'zone');
const managedRules = managedEntry
  ? (await cloud({ method: 'GET', path: `/zones/${zone.id}/rulesets/${managedEntry.id}` })).rules || [] : [];
if (!managedRules.some(rule => rule.ref === 'bookworm_free_managed')) {
  await cloud({ method: 'PUT', path: `/zones/${zone.id}/rulesets/phases/http_request_firewall_managed/entrypoint`, body: {
    rules: [...managedRules, {
      ref: 'bookworm_free_managed', description: 'Bookworm free managed WAF', enabled: true,
      action: 'execute', expression: 'http.host eq "listen.takagihub.online"', action_parameters: { id: freeManagedRuleset.id },
    }],
  } });
}
const rateRuleset = rulesets.find(item => item.phase === 'http_ratelimit' && item.kind === 'zone');
let rateRules = [];
if (rateRuleset) {
  const current = await cloud({ method: 'GET', path: `/zones/${zone.id}/rulesets/${rateRuleset.id}` });
  rateRules = current.rules || [];
}
if (!rateRules.some(rule => rule.ref === 'bookworm_auth_rate')) {
  if (rateRules.length !== 0) throw new Error('An existing rate rule consumes the free allowance; explicit reconciliation is required');
  await cloud({ method: 'PUT', path: `/zones/${zone.id}/rulesets/phases/http_ratelimit/entrypoint`, body: {
    rules: [{
      ref: 'bookworm_auth_rate', description: 'Bookworm authentication POST rate limit', enabled: true, action: 'block',
      expression: '(http.host eq "listen.takagihub.online" and http.request.method eq "POST" and http.request.uri.path in {"/backend/api/user/auth/login" "/backend/api/user/auth/register" "/backend/api/user/auth/password"})',
      ratelimit: { characteristics: ['cf.colo.id', 'ip.src'], period: 10, requests_per_period: 10, mitigation_timeout: 10 },
    }],
  } });
}
const workerRoutes = await cloud({ method: 'GET', path: `/zones/${zone.id}/workers/routes` });
const existingRoute = workerRoutes.find(route => route.pattern === 'listen.takagihub.online/*');
if (existingRoute && existingRoute.script !== workerName) throw new Error('Another Worker owns the public route');
if (!existingRoute) await cloud({ method: 'POST', path: `/zones/${zone.id}/workers/routes`, body: { pattern: 'listen.takagihub.online/*', script: workerName } });
Object.assign(manifest, { ready: false, infrastructureConfigured: true, websiteAppId: website.id, originAppId: origin.id, tunnelId: tunnel.id, workerName, vercelDeploymentId: deployment.id, verificationRequired: true });
await save('deployment.json', manifest);
console.log('Infrastructure configured. Keep ready=false until DNS, origin rejection, version hashes and backend read acceptance are complete.');

import json
import os
import zipfile
from pathlib import Path
from ai_features import apply_ai_features


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / 'frontend/.design/cloud-deployment'
OUTPUT = PRIVATE / 'docker-stack'
SERVICES = {'service-user': 8511, 'service-account': 8521, 'service-album': 8531,
            'service-search': 8541, 'service-order': 8551, 'service-payment': 8561,
            'service-dispatch': 8571, 'service-ai': 8591, 'server-gateway': 8500}


def property_value(value):
    if isinstance(value, bool):
        value = str(value).lower()
    escaped = str(value).replace('\\', '\\\\').replace('\n', '\\n').replace('\r', '\\r')
    return ''.join(char if ord(char) < 128 else '\\u' + format(ord(char), '04x') for char in escaped)


def main():
    connection = json.loads((PRIVATE / 'connection.json').read_text(encoding='utf-8-sig'))
    identity = ROOT / 'frontend/.design/bookworm-cloud-tunnel'
    known_hosts = ROOT / 'frontend/.design/cloud-known-hosts'
    token = PRIVATE / 'public-access/tunnel-token.txt'
    for path in [identity, known_hosts, token]:
        if not path.is_file():
            raise RuntimeError('Missing existing private Docker mount: ' + path.name)
    alias = 'bookworm-ecs-' + connection['instanceId']
    if not any(line.split()[0] == alias for line in known_hosts.read_text(encoding='utf-8').splitlines() if line.strip() and not line.startswith('#')):
        raise RuntimeError('Trusted SSH alias missing; run existing SSH configuration preparation first')
    OUTPUT.mkdir(parents=True, exist_ok=True)
    previous_path = OUTPUT / 'compose.json'
    previous_services = json.loads(previous_path.read_text(encoding='utf-8-sig')).get('services', {}) if previous_path.is_file() else {}
    common = {'restart': 'no', 'logging': {'driver': 'json-file', 'options': {'max-size': '10m', 'max-file': '3'}}}
    def build(file, **arguments):
        return {'context': str(ROOT), 'dockerfile': '环境搭建/cloud/docker/' + file, 'args': arguments}
    mounts = lambda source, target: {'type': 'bind', 'source': str(source), 'target': target, 'read_only': True}
    services = {'ssh-tunnel': {**common, 'build': build('Dockerfile.ssh'), 'image': 'bookworm/ssh-tunnel:local',
        'networks': ['local'], 'ports': ['127.0.0.1:8500:8500', '127.0.0.1:19000:19000'],
        'environment': {'BOOKWORM_SSH_HOST': connection['serverAddress'], 'BOOKWORM_SSH_ALIAS': alias},
        'volumes': [mounts(identity, '/run/bookworm/identity'), mounts(known_hosts, '/run/bookworm/known_hosts')],
        'healthcheck': {'test': ['CMD', 'curl', '-fsS', '--max-time', '3', 'http://127.0.0.1:19000/minio/health/ready'], 'interval': '10s', 'timeout': '5s', 'retries': 6, 'start_period': '15s'}}}
    for name, port in SERVICES.items():
        config = json.loads((PRIVATE / 'java' / name / 'spring-application.json').read_text(encoding='utf-8-sig'))
        config.update({'server.port': port, 'server.address': '127.0.0.1', 'spring.cloud.nacos.discovery.ip': '127.0.0.1',
                       'spring.elasticsearch.uris': 'http://elasticsearch:9200', 'ai.qdrant.base-url': 'http://qdrant:6333',
                       'ai.chat.base-url': 'http://host.docker.internal:3425/v1', 'vod.tempPath': '/tmp/bookworm-vod',
                       'xxl.job.executor.logpath': '/app/logs/service-dispatch/jobs', 'trace.log-dir': '/app/logs'})
        if name == 'server-gateway':
            config['server.address'] = '0.0.0.0'
        if name == 'service-user':
            config['listening.statistics.enabled'] = config.get('listening.statistics.enabled', False)
            feature_path = OUTPUT / 'features.json'
            if feature_path.is_file():
                features = json.loads(feature_path.read_text(encoding='utf-8-sig'))
                for flag in ('listening.statistics.enabled', 'study.enabled', 'study.statistics.enabled',
                             'study.offline-sync.enabled'):
                    if isinstance(features.get(flag), bool):
                        config[flag] = features[flag]
        if name in {'service-album', 'service-user'}:
            feature_path = OUTPUT / 'features.json'
            if feature_path.is_file():
                features = json.loads(feature_path.read_text(encoding='utf-8-sig'))
                if isinstance(features.get('search.index-notifications.enabled'), bool):
                    config['search.index-notifications.enabled'] = features['search.index-notifications.enabled']
                if isinstance(features.get('search.index-outbox.enabled'), bool):
                    config['search.index-outbox.enabled'] = features['search.index-outbox.enabled']
                if isinstance(features.get('search.index-outbox.poll-ms'), int):
                    config['search.index-outbox.poll-ms'] = features['search.index-outbox.poll-ms']
        if name == 'service-ai':
            local_path = OUTPUT / 'local-embedding.json'
            if local_path.is_file():
                local = json.loads(local_path.read_text(encoding='utf-8-sig'))
                for key in ['local-enabled', 'local-base-url', 'local-model', 'local-api-key', 'local-collection', 'local-threshold']:
                    name_key = 'ai.embedding.' + key
                    if name_key in local:
                        config[name_key] = local[name_key]
            feature_path = OUTPUT / 'features.json'
            if feature_path.is_file():
                features = json.loads(feature_path.read_text(encoding='utf-8-sig'))
                apply_ai_features(config, features)
        path = OUTPUT / (name + '.properties')
        path.write_text('\n'.join(key + '=' + property_value(value) for key, value in config.items()) + '\n', encoding='ascii')
        environment = {'TRACE_LOG_DIR': '/app/logs'}
        previous_environment = previous_services.get(name, {}).get('environment', {})
        for key in ['VOD_SECRET_ID', 'VOD_SECRET_KEY', 'SILICONFLOW_API_KEY', 'AI_CHAT_API_KEY', 'TURNSTILE_SECRET']:
            if os.environ.get(key):
                environment[key] = os.environ[key]
            elif previous_environment.get(key):
                environment[key] = previous_environment[key]
        if os.environ.get('TURNSTILE_HOSTNAMES'):
            environment['TURNSTILE_HOSTNAMES'] = os.environ['TURNSTILE_HOSTNAMES']
        if name == 'service-ai':
            for key in ['AI_OPS_KEY', 'AI_PROVIDER_PROXY_HOST', 'AI_PROVIDER_PROXY_PORT']:
                if os.environ.get(key):
                    environment[key] = os.environ[key]
                elif previous_environment.get(key):
                    environment[key] = previous_environment[key]
        module = name if name == 'server-gateway' else 'service/' + name
        artifact = OUTPUT / 'artifacts' / name
        artifact.mkdir(parents=True, exist_ok=True)
        jar = ROOT / 'tingshu-server' / module / 'target' / (name + '.jar')
        if not jar.is_file():
            raise RuntimeError('Missing application JAR: ' + name)
        with zipfile.ZipFile(jar) as source, zipfile.ZipFile(artifact / 'application.jar', 'w') as target:
            for entry in source.infolist():
                if not entry.filename.lower().endswith(('.jks', '.pem', '.key', '.keystore', '.p12', '.pfx')):
                    target.writestr(entry, source.read(entry.filename))
        java_build = {'context': str(artifact), 'dockerfile': str(ROOT / '环境搭建/cloud/docker/Dockerfile.java')}
        if name == 'service-album':
            java_build['args'] = {'INSTALL_CANVAS_TOOLS': 'true'}
        services[name] = {**common, 'image': 'bookworm/' + name + ':local', 'build': build('Dockerfile.java', MODULE=module),
            'network_mode': 'service:ssh-tunnel', 'mem_limit': '640m', 'environment': environment,
            'volumes': [mounts(path, '/run/bookworm/application.properties'),
                        {'type': 'bind', 'source': str(ROOT / 'tingshu-server/logs' / name), 'target': '/app/logs/' + name}],
            'depends_on': {'ssh-tunnel': {'condition': 'service_healthy'}, 'elasticsearch': {'condition': 'service_started'}, 'qdrant': {'condition': 'service_started'}},
            'healthcheck': {'test': ['CMD-SHELL', 'bash -c "echo > /dev/tcp/127.0.0.1/' + str(port) + '"'], 'interval': '10s', 'timeout': '5s', 'retries': 18, 'start_period': '40s'}}
        services[name]['build'] = java_build
        if name == 'service-user':
            key_source = ROOT / 'tingshu-server/service/service-user/src/main/resources/tingshu.jks'
            configured_key = config.get('AUTH_JKS_PATH')
            if configured_key:
                key_source = Path(configured_key)
            if not key_source.is_file():
                raise RuntimeError('Existing authentication keystore missing')
            services[name]['volumes'].append(mounts(key_source, '/run/bookworm/tingshu.jks'))
            environment['AUTH_JKS_PATH'] = '/run/bookworm/tingshu.jks'
        (ROOT / 'tingshu-server/logs' / name).mkdir(parents=True, exist_ok=True)
    services['service-search']['depends_on']['service-album'] = {'condition': 'service_healthy'}
    for name in ['service-order', 'service-ai']:
        for dependency in ['service-user', 'service-album', 'service-account']:
            services[name]['depends_on'][dependency] = {'condition': 'service_healthy'}
    services['origin'] = {**common, 'image': 'bookworm/origin:local', 'build': build('Dockerfile.origin'),
        'network_mode': 'service:ssh-tunnel', 'depends_on': {name: {'condition': 'service_healthy'} for name in SERVICES}}
    mcp_env = ROOT / 'frontend/.design/cloud-deployment/mcp-oauth/server.env'
    if not mcp_env.is_file():
        raise RuntimeError('MCP server environment file missing')
    services['mcp'] = {**common, 'image': 'bookworm/mcp:local', 'build': build('Dockerfile.mcp'),
        'network_mode': 'service:ssh-tunnel', 'env_file': [str(mcp_env)],
        'depends_on': {'ssh-tunnel': {'condition': 'service_healthy'}}}
    services['cloudflared'] = {**common, 'image': 'cloudflare/cloudflared:2026.11.2', 'network_mode': 'service:ssh-tunnel',
        'depends_on': {'origin': {'condition': 'service_started'}, 'mcp': {'condition': 'service_started'}}, 'volumes': [mounts(token, '/run/bookworm/tunnel-token')],
        'command': ['tunnel', '--no-autoupdate', '--protocol', 'http2', '--metrics', '127.0.0.1:18751', 'run', '--token-file', '/run/bookworm/tunnel-token']}
    (OUTPUT / 'compose.json').write_text(json.dumps({'services': services}, ensure_ascii=True, indent=2), encoding='utf-8')
    print('Private Docker configuration generated; credentials were not printed. Services:', len(services))


if __name__ == '__main__':
    main()

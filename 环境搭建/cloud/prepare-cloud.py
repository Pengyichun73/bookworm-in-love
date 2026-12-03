import base64
import json
import os
import re
import secrets
import shutil
import tarfile
from pathlib import Path


root = Path(__file__).resolve().parents[1]
project = root.parent
source = root / 'cloud'
private = project / 'frontend' / '.design' / 'cloud-deployment'
release = private / 'release'
cloud = release / 'cloud'
cloud.mkdir(parents=True, exist_ok=True)
for relative in ['compose.yaml', 'initdb/00-databases.sh', 'seata/application.yml']:
    target = cloud / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source / relative, target)
shutil.copyfile(root / 'rabbitmq_delayed_message_exchange-3.12.0.ez', release / 'rabbitmq_delayed_message_exchange-3.12.0.ez')
env_file = private / '.env'
if not env_file.exists():
    names = ['MYSQL_ROOT_PASSWORD', 'MYSQL_PASSWORD', 'REDIS_PASSWORD', 'MONGO_PASSWORD', 'RABBITMQ_PASSWORD', 'MINIO_PASSWORD', 'SEATA_CONSOLE_PASSWORD']
    env_file.write_text(''.join(f'{name}={secrets.token_hex(24)}\n' for name in names), encoding='utf-8')
os.chmod(env_file, 0o600)
credentials = dict(line.split('=', 1) for line in env_file.read_text().splitlines() if '=' in line)
if 'SEATA_JWT_SECRET' not in credentials:
    credentials['SEATA_JWT_SECRET'] = base64.b64encode(secrets.token_bytes(32)).decode()
    with env_file.open('a', encoding='utf-8') as output:
        output.write('SEATA_JWT_SECRET=' + credentials['SEATA_JWT_SECRET'] + '\n')
shutil.copyfile(env_file, cloud / '.env')
for name, target in [('nacos_config', '10-nacos.sql'), ('seata', '20-seata.sql')]:
    sql = (root / (name + '.sql')).read_text(encoding='utf-8-sig')
    sql = re.sub(r'^INSERT INTO .*?;\s*$', '', sql, flags=re.MULTILINE)
    sql = f'USE `{name}`;\n' + sql
    (cloud / 'initdb' / target).write_text(sql, encoding='utf-8', newline='\n')
databases = {f'service-{name}': f'tingshu_{name}' for name in ['user', 'album', 'order', 'account', 'dispatch', 'payment', 'live', 'ai']}
services = ['server-gateway', 'service-search', *databases]
for service in services:
    properties = {
        'spring.cloud.nacos.server-addr': '127.0.0.1:18848',
        'spring.cloud.nacos.discovery.server-addr': '127.0.0.1:18848',
        'spring.cloud.nacos.config.server-addr': '127.0.0.1:18848',
        'spring.cloud.nacos.discovery.ip': '127.0.0.1',
        'server.address': '127.0.0.1',
        'spring.data.redis.host': '127.0.0.1',
        'spring.data.redis.port': 16379,
        'spring.data.redis.password': credentials['REDIS_PASSWORD'],
        'spring.data.mongodb.uri': f'mongodb://bookworm:{credentials["MONGO_PASSWORD"]}@127.0.0.1:27018/tingshu?authSource=admin',
        'spring.rabbitmq.host': '127.0.0.1',
        'spring.rabbitmq.port': 15673,
        'spring.rabbitmq.username': 'bookworm',
        'spring.rabbitmq.password': credentials['RABBITMQ_PASSWORD'],
        'spring.elasticsearch.uris': 'http://127.0.0.1:19200',
        'minio.endpointUrl': 'http://127.0.0.1:19000',
        'minio.publicBaseUrl': os.getenv('MINIO_PUBLIC_BASE_URL', credentials.get('MINIO_PUBLIC_BASE_URL', '')),
        'minio.accessKey': credentials.get('MINIO_ROOT_USER', 'bookworm'),
        'minio.secretKey': credentials['MINIO_PASSWORD'],
        'ai.qdrant.base-url': 'http://127.0.0.1:16333',
        'seata.registry.type': 'file',
        'seata.config.type': 'file',
        'seata.tx-service-group': 'default_tx_group',
        'seata.service.vgroup-mapping.default_tx_group': 'default',
        'seata.service.grouplist.default': '127.0.0.1:18091',
        'wechat.v3pay.enabled': False,
    }
    if service in databases:
        properties.update({
            'spring.datasource.url': f'jdbc:mysql://127.0.0.1:13307/{databases[service]}?serverTimezone=Asia/Shanghai&characterEncoding=utf8&useUnicode=true&useSSL=false&allowPublicKeyRetrieval=true',
            'spring.datasource.username': 'bookworm',
            'spring.datasource.password': credentials['MYSQL_PASSWORD'],
        })
    if service == 'service-dispatch':
        properties['xxl.job.admin.addresses'] = os.getenv('XXL_JOB_ADMIN_ADDRESSES', '')
        properties['xxl.job.executor.logpath'] = str(private / 'xxl-job' / service)
    if service == 'service-user':
        properties['AUTH_JKS_PATH'] = str(project / 'tingshu-server/service/service-user/src/main/resources/tingshu.jks')
    if service == 'service-album' and (os.getenv('VOD_APP_ID') or credentials.get('VOD_APP_ID')):
        properties['vod.appId'] = os.getenv('VOD_APP_ID') or credentials['VOD_APP_ID']
    path = private / 'java' / service
    path.mkdir(parents=True, exist_ok=True)
    (path / 'spring-application.json').write_text(json.dumps(properties, ensure_ascii=False, indent=2), encoding='utf-8')
    lines = []
    for key, value in properties.items():
        text = str(value).lower() if isinstance(value, bool) else str(value)
        escaped = json.dumps(text, ensure_ascii=True)[1:-1]
        lines.append(f'{key}={escaped}\n')
    (path / 'application.properties').write_text(''.join(lines), encoding='ascii')
def archive_permissions(info):
    info.uid = 0
    info.gid = 0
    info.uname = ''
    info.gname = ''
    info.mode = 0o755 if info.isdir() else (0o600 if Path(info.name).name == '.env' else 0o644)
    return info


archive = private / 'middleware.tar.gz'
with tarfile.open(archive, 'w:gz') as package:
    package.add(release, arcname='.', filter=archive_permissions)
os.chmod(archive, 0o600)
print('Prepared middleware archive and private per-service Java configurations under frontend/.design/cloud-deployment. No business SQL data included.')

import argparse
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import time


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / 'frontend/.design/cloud-deployment/ai-complete-acceptance'


def docker(*arguments, timeout=40, input_text=None):
    result = subprocess.run(['docker', *arguments], input=input_text, capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=timeout)
    if result.returncode:
        raise RuntimeError('Docker operation failed; inspect private acceptance logs')
    return result.stdout


def properties(path):
    values = {}
    for line in path.read_text(encoding='ascii').splitlines():
        if '=' not in line or line.startswith('#'):
            continue
        key, value = line.split('=', 1)
        value = re.sub(r'\\u([0-9a-fA-F]{4})', lambda match: chr(int(match[1], 16)), value)
        values[key] = value.replace('\\\\', '\\').replace('\\:', ':').replace('\\=', '=')
    return values


def request(ssh, path, key='', method='GET', body=None, timeout=35):
    config = ''
    if key:
        config += 'header = "X-AI-Ops-Key: ' + key + '"\n'
    if body is not None:
        encoded = json.dumps(body, ensure_ascii=False).replace('\\', '\\\\').replace('"', '\\"')
        config += 'data-binary = "' + encoded + '"\n'
    return docker('exec', '-i', ssh, 'curl', '-sS', '--max-time', str(timeout - 2), '--config', '-', '-X', method,
                  '-H', 'Content-Type: application/json', '-w', '\nHTTP_STATUS:%{http_code}', 'http://127.0.0.1:8592' + path,
                  input_text=config, timeout=timeout)


def main():
    parser = argparse.ArgumentParser(description='Explicitly authorized real AI acceptance; never changes production containers')
    parser.add_argument('--prepare-data', action='store_true', help='back up scoped FAQ and apply only A1 FAQ plus A4/A5 auxiliary-table SQL')
    parser.add_argument('--models', action='store_true', help='allow at most two real chat requests, each bounded by service call budget')
    parser.add_argument('--provider-proxy-port', type=int, help='optional existing host proxy port for this temporary container only')
    args = parser.parse_args()
    PRIVATE.mkdir(parents=True, exist_ok=True)
    containers = json.loads(docker('inspect', 'bookworm-local-service-ai-1'))
    current = containers[0]
    mounts = [mount for mount in current['Mounts'] if mount['Destination'] == '/run/bookworm/application.properties']
    if len(mounts) != 1:
        raise RuntimeError('Expected uniquely mounted current AI properties')
    configuration = properties(Path(mounts[0]['Source']))
    ssh = 'bookworm-local-ssh-tunnel-1'
    key = secrets.token_urlsafe(36)
    overrides = {'server.port': 8592, 'spring.cloud.nacos.discovery.register-enabled': False,
                 'ai.ingestion.enabled': False, 'ai.ingestion.events-enabled': False, 'ai.management.key': key,
                 'ai.chat.timeout-seconds': 40}
    if args.provider_proxy_port:
        if not 1 <= args.provider_proxy_port <= 65535:
            raise RuntimeError('Proxy port invalid')
        overrides.update({'ai.provider-proxy.host': 'host.docker.internal', 'ai.provider-proxy.port': args.provider_proxy_port})
    environment = [value for value in current['Config']['Env'] if value.split('=', 1)[0] in ['SILICONFLOW_API_KEY', 'AI_CHAT_API_KEY']]
    environment.append('SPRING_APPLICATION_JSON=' + json.dumps(overrides, ensure_ascii=True))
    (PRIVATE / 'runtime.env').write_text('\n'.join(environment) + '\n', encoding='utf-8')
    report = {'scope': 'isolated current-code service on shared existing middleware; no production replacement', 'checks': [], 'modelRequests': 0}
    forward = None
    temporary = False
    try:
        if args.prepare_data:
            import pymysql
            from pymysql.constants import CLIENT
            ssh_info = json.loads(docker('inspect', ssh))[0]
            variables = dict(value.split('=', 1) for value in ssh_info['Config']['Env'] if '=' in value)
            host = variables['BOOKWORM_SSH_HOST']
            alias = variables['BOOKWORM_SSH_ALIAS']
            identity = ROOT / 'frontend/.design/bookworm-cloud-tunnel'
            known = ROOT / 'frontend/.design/cloud-known-hosts'
            forward = subprocess.Popen(['ssh', '-N', '-o', 'BatchMode=yes', '-o', 'ExitOnForwardFailure=yes', '-o', 'StrictHostKeyChecking=yes',
                                        '-o', 'UserKnownHostsFile=' + str(known), '-o', 'HostKeyAlias=' + alias,
                                        '-i', str(identity), '-L', '127.0.0.1:13308:127.0.0.1:3307', 'bookworm-deploy@' + host],
                                       stdout=subprocess.DEVNULL, stderr=(PRIVATE / 'database-forward.log').open('w'),
                                       creationflags=subprocess.CREATE_NO_WINDOW if os.name == 'nt' else 0)
            time.sleep(3)
            if forward.poll() is not None:
                raise RuntimeError('Scoped database forward failed; did not modify host trust')
            connection = pymysql.connect(host='127.0.0.1', port=13308, user=configuration['spring.datasource.username'],
                                         password=configuration['spring.datasource.password'], database='tingshu_ai', charset='utf8mb4',
                                         cursorclass=pymysql.cursors.DictCursor, client_flag=CLIENT.MULTI_STATEMENTS, connect_timeout=8)
            try:
                with connection.cursor() as cursor:
                    cursor.execute("SELECT * FROM ai_kb_document WHERE title IN ('会员与订阅说明','订单与支付常见问题','播放与加载问题排查','字幕提交与知识范围','公开资料助手能力与引用说明')")
                    backup = PRIVATE / ('faq-before-' + str(time.time_ns()) + '.json')
                    backup.write_text(json.dumps(cursor.fetchall(), ensure_ascii=False, default=str, indent=2), encoding='utf-8')
                    report['backup'] = backup.name
                    for name in ['2026-12-07-AI反馈运营闭环.sql', '2026-12-07-AI知识治理FAQ.sql']:
                        if '知识治理' in name and configuration.get('ai.ingestion.enabled', 'false').lower() == 'true':
                            raise RuntimeError('Live ingestion is enabled; refusing unbudgeted FAQ changes')
                        cursor.execute((ROOT / 'backend/sql' / name).read_text(encoding='utf-8'))
                        while cursor.nextset():
                            pass
                        report.setdefault('appliedScripts', []).append(name)
                    connection.commit()
                    cursor.execute("SELECT id FROM ai_kb_document WHERE title IN ('会员与订阅说明','订单与支付常见问题','播放与加载问题排查','字幕提交与知识范围','公开资料助手能力与引用说明') AND owner_user_id IS NULL AND status='active' AND is_deleted=0")
                    faq_ids = [row['id'] for row in cursor.fetchall()]
                    report['faqSources'] = len(faq_ids)
                report['dataScriptsApplied'] = True
            finally:
                connection.close()
        else:
            faq_ids = []
        docker('run', '-d', '--name', 'bookworm-ai-acceptance', '--network', 'container:' + ssh,
               '--env-file', str(PRIVATE / 'runtime.env'),
               '--mount', 'type=bind,source=' + mounts[0]['Source'] + ',target=/run/bookworm/application.properties,readonly',
               '--mount', 'type=bind,source=' + str((ROOT / 'tingshu-server/service/service-ai/target/service-ai.jar').resolve()) + ',target=/app/application.jar,readonly',
               current['Config']['Image'], timeout=40)
        temporary = True
        for _ in range(60):
            try:
                raw = request(ssh, '/api/ai/kb/metrics', key, timeout=5)
                if 'HTTP_STATUS:200' in raw:
                    break
            except Exception:
                pass
            time.sleep(2)
        else:
            raise RuntimeError('Acceptance service not ready')
        for label, path, supplied, expected in [
            ('management-requires-key', '/api/ai/kb/metrics', '', '403'),
            ('sources-read', '/api/ai/kb/sources?page=1&size=5', key, '200'),
            ('revision-read', '/api/ai/kb/revisions?page=1&size=5', key, '200'),
            ('feedback-read', '/api/ai/kb/feedback?page=1&size=5', key, '200'),
        ]:
            raw = request(ssh, path, supplied)
            report['checks'].append({'name': label, 'passed': 'HTTP_STATUS:' + expected in raw})
        for identity in faq_ids:
            raw = request(ssh, f'/api/ai/kb/sources/faq/{identity}/refresh', key, 'POST', {})
            report['checks'].append({'name': 'stage-faq-' + str(identity), 'passed': '"code":200' in raw})
            if args.models:
                built = request(ssh, f'/api/ai/kb/sources/faq/{identity}/build', key, 'POST', {}, timeout=80)
                report['checks'].append({'name': 'build-faq-' + str(identity), 'passed': '"code":200' in built,
                                         'note': 'task acknowledgement; verify active revision below'})
        source_state = request(ssh, '/api/ai/kb/sources?page=1&size=100', key)
        (PRIVATE / 'source-state.json').write_text(source_state.split('\nHTTP_STATUS:')[0], encoding='utf-8')
        report['faqStageRecords'] = [row for row in json.loads(source_state.split('\nHTTP_STATUS:')[0])['data'] if row['source_kind'] == 'faq' and row['source_id'] in faq_ids]
        for label, body in [
            ('business-stream', {'sessionId': 'acceptance-public', 'question': '有哪些热门创作者'}),
            ('bounded-analysis-reject', {'sessionId': 'acceptance-bound', 'question': '不要剧透', 'analysisMode': 'summary'}),
        ]:
            raw = request(ssh, '/api/ai/chat/stream', method='POST', body=body, timeout=25)
            (PRIVATE / (label + '.sse')).write_text(raw, encoding='utf-8')
            report['checks'].append({'name': label, 'passed': 'event:done' in raw and 'event:result' in raw and 'event:error' not in raw})
        marker = 'AI验收反馈-' + secrets.token_hex(5)
        request(ssh, '/api/ai/feedback', method='POST', body={'traceId': 'a' * 32, 'question': marker,
                'answerDigest': '验收专用合成反馈，不涉及真实订单或用户', 'helpful': False, 'reason': '验证知识运营处理记录'})
        raw = request(ssh, '/api/ai/kb/feedback?page=1&size=50', key)
        payload = json.loads(raw.split('\nHTTP_STATUS:')[0])
        records = [row for row in payload['data'] if row['question'] == marker]
        if len(records) == 1:
            identity = records[0]['id']
            result = request(ssh, f'/api/ai/kb/feedback/{identity}/resolution', key, 'PUT', {'state': 'not_a_gap', 'note': '验收专用合成反馈：仅验证持久化，不代表业务知识缺陷', 'faqId': None})
            readback = json.loads(request(ssh, '/api/ai/kb/feedback?page=1&size=50', key).split('\nHTTP_STATUS:')[0])
            report['checks'].append({'name': 'feedback-resolution-persisted', 'passed': any(row['id'] == identity and row['resolution_state'] == 'not_a_gap' for row in readback['data'])})
            report['syntheticFeedbackId'] = identity
        evaluation = request(ssh, '/api/ai/eval/run', key, 'POST', {'datasetVersion': 'acceptance-' + str(int(time.time())), 'allowModelCalls': False,
                'cases': [{'caseId': 'missing-track', 'question': '不要剧透', 'analysisMode': 'summary'}]})
        evaluation_data = json.loads(evaluation.split('\nHTTP_STATUS:')[0])
        if evaluation_data.get('code') == 200:
            run = evaluation_data['data']
            report['evaluationRunId'] = run['id']
            report['checks'].append({'name': 'evaluation-does-not-invent-accuracy', 'passed': run.get('answerAccuracy') is None and run.get('hallucinationRate') is None})
            review = request(ssh, f"/api/ai/eval/{run['id']}/review", key, 'POST', {'caseId': 'missing-track', 'answerCorrect': None,
                  'citationCorrect': None, 'refusalCorrect': None, 'toolCorrect': None, 'unsupportedClaims': 0, 'totalClaims': 0,
                  'goldUnits': [], 'rankedUnits': [], 'k': 4, 'note': '验收代理核对：缺少声音ID时要求打开具体声音，无模型调用，无需知识召回；不是独立人工金标准确率样本'})
            report_data = json.loads(request(ssh, f"/api/ai/eval/{run['id']}/report", key).split('\nHTTP_STATUS:')[0])
            report['checks'].append({'name': 'human-review-na-denominators', 'passed': report_data.get('code') == 200 and report_data['data']['reviewed']['answerCases'] == 0})
        else:
            report['checks'].append({'name': 'evaluation-create', 'passed': False})
        if args.models:
            for number, question in enumerate(['免费试听是不是整张专辑都免费？', '字幕可以上传哪些格式？']):
                raw = request(ssh, '/api/ai/chat/stream', method='POST', body={'sessionId': 'acceptance-real-' + str(number), 'question': question}, timeout=95)
                (PRIVATE / ('real-model-' + str(number) + '.sse')).write_text(raw, encoding='utf-8')
                report['modelRequests'] += 1
                report['checks'].append({'name': 'real-model-' + str(number), 'passed': 'event:done' in raw and 'event:error' not in raw,
                                         'note': 'transport terminal only; inspect source/answer separately, not accuracy score'})
        (PRIVATE / 'metrics-after.json').write_text(request(ssh, '/api/ai/kb/metrics', key).split('\nHTTP_STATUS:')[0], encoding='utf-8')
        report['passed'] = all(check['passed'] for check in report['checks'])
    except Exception as failure:
        report['failureType'] = type(failure).__name__
        report['passed'] = False
    finally:
        if temporary:
            (PRIVATE / 'runtime.log').write_text(docker('logs', '--tail', '150', 'bookworm-ai-acceptance'), encoding='utf-8')
            docker('stop', 'bookworm-ai-acceptance', timeout=40)
            docker('rm', 'bookworm-ai-acceptance')
        if forward is not None:
            forward.terminate()
            forward.wait(timeout=10)
        (PRIVATE / 'runtime-report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
        (PRIVATE / 'runtime.env').unlink(missing_ok=True)
        print(json.dumps(report, ensure_ascii=False))


if __name__ == '__main__':
    main()

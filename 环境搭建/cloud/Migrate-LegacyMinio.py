import argparse
import datetime
import hashlib
import hmac
import json
import mimetypes
import os
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ElementTree
from pathlib import Path


class Storage:
    def __init__(self, endpoint, access_key=None, secret_key=None):
        self.endpoint = endpoint.rstrip('/')
        self.access_key = access_key
        self.secret_key = secret_key
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def request(self, method, path, query=None, body=b'', content_type=None):
        encoded_path = urllib.parse.quote(path, safe='/~')
        encoded_query = '&'.join(
            urllib.parse.quote(str(key), safe='~') + '=' + urllib.parse.quote(str(value), safe='~')
            for key, value in sorted((query or {}).items())
        )
        headers = {}
        if content_type:
            headers['Content-Type'] = content_type
        if self.access_key:
            timestamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
            date = timestamp[:8]
            payload_hash = hashlib.sha256(body).hexdigest()
            host = urllib.parse.urlsplit(self.endpoint).netloc
            canonical_headers = f'host:{host}\nx-amz-content-sha256:{payload_hash}\nx-amz-date:{timestamp}\n'
            signed_headers = 'host;x-amz-content-sha256;x-amz-date'
            canonical = '\n'.join([method, encoded_path, encoded_query, canonical_headers, signed_headers, payload_hash])
            scope = f'{date}/us-east-1/s3/aws4_request'
            message = f'AWS4-HMAC-SHA256\n{timestamp}\n{scope}\n{hashlib.sha256(canonical.encode()).hexdigest()}'
            signing_key = ('AWS4' + self.secret_key).encode()
            for part in [date, 'us-east-1', 's3', 'aws4_request']:
                signing_key = hmac.new(signing_key, part.encode(), hashlib.sha256).digest()
            signature = hmac.new(signing_key, message.encode(), hashlib.sha256).hexdigest()
            headers.update({
                'x-amz-date': timestamp,
                'x-amz-content-sha256': payload_hash,
                'Authorization': f'AWS4-HMAC-SHA256 Credential={self.access_key}/{scope}, SignedHeaders={signed_headers}, Signature={signature}',
            })
        url = self.endpoint + encoded_path + ('?' + encoded_query if encoded_query else '')
        request = urllib.request.Request(url, data=body if method in ['PUT', 'POST'] else None, headers=headers, method=method)
        return self.opener.open(request, timeout=60)

    def objects(self, bucket):
        continuation = None
        while True:
            query = {'list-type': '2'}
            if continuation:
                query['continuation-token'] = continuation
            with self.request('GET', '/' + bucket, query) as response:
                document = ElementTree.fromstring(response.read())
            for item in document.findall('{*}Contents'):
                yield item.findtext('{*}Key')
            if document.findtext('{*}IsTruncated') != 'true':
                return
            continuation = document.findtext('{*}NextContinuationToken')
            if not continuation:
                raise RuntimeError('存储分页响应缺少 continuation token，停止迁移。')


def migrate(args):
    credentials = dict(line.split('=', 1) for line in args.credentials_file.read_text(encoding='utf-8').splitlines() if '=' in line)
    source = Storage(args.source)
    target = Storage(args.target, credentials.get('MINIO_ROOT_USER', 'bookworm'), credentials['MINIO_PASSWORD'])
    bucket_path = '/' + args.bucket
    try:
        with target.request('HEAD', bucket_path):
            pass
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise
        with target.request('PUT', bucket_path):
            pass
    manifest = []
    for key in source.objects(args.bucket):
        object_path = bucket_path + '/' + key
        with source.request('GET', object_path) as response:
            content = response.read()
            content_type = response.headers.get('Content-Type', 'application/octet-stream')
        if content_type == 'application/octet-stream':
            image_types = {'.webp': 'image/webp', '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif'}
            content_type = image_types.get(Path(key).suffix.lower()) or mimetypes.guess_type(key)[0] or content_type
        digest = hashlib.sha256(content).hexdigest()
        existing = None
        existing_content_type = None
        try:
            with target.request('GET', object_path) as response:
                existing = hashlib.sha256(response.read()).hexdigest()
                existing_content_type = response.headers.get('Content-Type')
        except urllib.error.HTTPError as error:
            if error.code != 404:
                raise
        if existing is not None and existing != digest:
            raise RuntimeError(f'目标对象内容冲突，未覆盖：{key}')
        if existing is None or existing_content_type != content_type:
            with target.request('PUT', object_path, body=content, content_type=content_type):
                pass
        with target.request('GET', object_path) as response:
            if hashlib.sha256(response.read()).hexdigest() != digest:
                raise RuntimeError(f'迁移后内容校验不一致：{key}')
        action = 'copied' if existing is None else ('metadata_updated' if existing_content_type != content_type else 'unchanged')
        manifest.append({'key': key, 'bytes': len(content), 'sha256': digest, 'contentType': content_type, 'action': action})
    if args.public_read:
        policy = {'Version': '2012-10-17', 'Statement': [
            {'Effect': 'Allow', 'Principal': {'AWS': ['*']}, 'Action': ['s3:GetObject'], 'Resource': [f'arn:aws:s3:::{args.bucket}/*']}
        ]}
        try:
            with target.request('GET', bucket_path, {'policy': ''}) as response:
                current = json.loads(response.read())
            if current != policy:
                raise RuntimeError('目标桶已有不同策略，未覆盖。请审查后单独处理。')
        except urllib.error.HTTPError as error:
            if error.code != 404:
                raise
            with target.request('PUT', bucket_path, {'policy': ''}, json.dumps(policy).encode(), 'application/json'):
                pass
    report = {'objects': manifest, 'count': len(manifest), 'bytes': sum(item['bytes'] for item in manifest), 'verified': True}
    args.manifest.parent.mkdir(parents=True, exist_ok=True)
    args.manifest.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    os.chmod(args.manifest, 0o600)
    print(json.dumps({key: value for key, value in report.items() if key != 'objects'}, ensure_ascii=False))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description='迁移公开可读旧 MinIO 桶，保留对象名，不覆盖冲突对象，不删除源文件。')
    parser.add_argument('--source', required=True)
    parser.add_argument('--target', required=True)
    parser.add_argument('--bucket', default='tingshu')
    parser.add_argument('--credentials-file', type=Path, required=True)
    parser.add_argument('--manifest', type=Path, required=True)
    parser.add_argument('--public-read', action='store_true')
    migrate(parser.parse_args())

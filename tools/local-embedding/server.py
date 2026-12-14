import argparse
import json
import os
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import torch
from transformers import AutoModel, AutoTokenizer


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--model-path', required=True)
    parser.add_argument('--port', type=int, default=18081)
    parser.add_argument('--host', default='127.0.0.1')
    args = parser.parse_args()
    token = os.environ.get('BOOKWORM_EMBEDDING_TOKEN', '')
    if args.host != '127.0.0.1' and len(token) < 32:
        raise RuntimeError('Non-loopback binding requires a strong service token')
    if not torch.cuda.is_available():
        raise RuntimeError('CUDA is required; CPU fallback is disabled')
    tokenizer = AutoTokenizer.from_pretrained(args.model_path, local_files_only=True)
    model = AutoModel.from_pretrained(args.model_path, local_files_only=True).to('cuda').eval()
    model_id = 'BAAI/bge-large-zh-v1.5'
    if model.config.hidden_size != 1024:
        raise RuntimeError('Expected 1024-dimensional BGE model')
    lock = threading.Lock()

    class Handler(BaseHTTPRequestHandler):
        def authorized(self):
            return not token or secrets.compare_digest(self.headers.get('Authorization', ''), 'Bearer ' + token)

        def log_message(self, *_):
            pass

        def send_json(self, status, payload):
            content = json.dumps(payload, ensure_ascii=False).encode('utf-8')
            self.send_response(status)
            self.send_header('Content-Type', 'application/json; charset=utf-8')
            self.send_header('Content-Length', str(len(content)))
            self.end_headers()
            self.wfile.write(content)

        def do_GET(self):
            if not self.authorized():
                return self.send_json(401, {'error': 'unauthorized'})
            if self.path != '/health':
                return self.send_json(404, {'error': 'not_found'})
            self.send_json(200, {'model': model_id, 'device': str(next(model.parameters()).device),
                                 'gpu': torch.cuda.get_device_name(0), 'dimensions': 1024})

        def do_POST(self):
            if not self.authorized():
                return self.send_json(401, {'error': 'unauthorized'})
            if self.path != '/v1/embeddings':
                return self.send_json(404, {'error': 'not_found'})
            try:
                length = int(self.headers.get('Content-Length', '0'))
                if length <= 0 or length > 262144:
                    raise ValueError('Invalid request size')
                body = json.loads(self.rfile.read(length))
                texts = body.get('input')
                if (body.get('model') != model_id or body.get('dimensions', 1024) != 1024
                        or not isinstance(texts, list) or not 1 <= len(texts) <= 32
                        or any(not isinstance(text, str) or not text.strip() or len(text) > 16000 for text in texts)):
                    raise ValueError('Invalid model, dimensions or input')
            except (ValueError, TypeError):
                return self.send_json(400, {'error': 'invalid_request'})
            if not lock.acquire(blocking=False):
                return self.send_json(429, {'error': 'busy'})
            try:
                vectors = []
                with torch.inference_mode():
                    for offset in range(0, len(texts), 8):
                        inputs = tokenizer(texts[offset:offset + 8], padding=True, truncation=True,
                                           max_length=512, return_tensors='pt').to('cuda')
                        output = model(**inputs).last_hidden_state[:, 0]
                        if output.device.type != 'cuda':
                            raise RuntimeError('Inference did not execute on CUDA')
                        output = torch.nn.functional.normalize(output, p=2, dim=1)
                        if not torch.isfinite(output).all():
                            raise RuntimeError('Non-finite vector')
                        vectors.extend(output.cpu().tolist())
                self.send_json(200, {'model': model_id, 'device': 'cuda:0', 'data': [
                    {'index': index, 'embedding': vector} for index, vector in enumerate(vectors)]})
            except Exception:
                self.send_json(503, {'error': 'inference_failed'})
            finally:
                lock.release()

    print(json.dumps({'ready': True, 'port': args.port, 'model': model_id, 'device': 'cuda:0'}), flush=True)
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == '__main__':
    main()

import argparse
import bisect
from collections import deque
import json
import hashlib
import os
from pathlib import Path
import secrets
import select
import socket
import threading
import time
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import torch
from transformers import AutoModel, AutoTokenizer


class InferenceGate:
    def __init__(self):
        self.condition = threading.Condition()
        self.busy = False
        self.waiting_queries = 0

    @contextmanager
    def acquire(self, workload, check_connection):
        deadline = time.monotonic() + (5 if workload == 'query' else 30)
        with self.condition:
            if workload == 'query':
                self.waiting_queries += 1
            try:
                while self.busy or (workload == 'background' and self.waiting_queries):
                    check_connection()
                    remaining = deadline - time.monotonic()
                    if remaining <= 0:
                        raise TimeoutError('GPU queue wait expired')
                    self.condition.wait(min(remaining, 0.1))
                check_connection()
                self.busy = True
            finally:
                if workload == 'query':
                    self.waiting_queries -= 1
                    self.condition.notify_all()
        try:
            yield
        finally:
            with self.condition:
                self.busy = False
                self.condition.notify_all()


class BoundedEmbeddingServer(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 8

    def __init__(self, address, handler):
        super().__init__(address, handler)
        self.workers = threading.BoundedSemaphore(8)

    def process_request(self, request, client_address):
        if not self.workers.acquire(blocking=False):
            try:
                request.settimeout(1)
                payload = b'{"error":"capacity_exceeded"}'
                request.sendall(b'HTTP/1.0 503 Service Unavailable\r\nContent-Type: application/json\r\n'
                                b'Retry-After: 1\r\nConnection: close\r\nContent-Length: '
                                + str(len(payload)).encode('ascii') + b'\r\n\r\n' + payload)
            except OSError:
                pass
            finally:
                self.shutdown_request(request)
            return
        try:
            request.settimeout(60)
            super().process_request(request, client_address)
        except Exception:
            self.workers.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.workers.release()


class EmbeddingItem:
    def __init__(self, text, workload, token_length=None, enqueued_at=None):
        self.text = text
        self.workload = workload
        self.done = threading.Event()
        self.vector = None
        self.error = None
        self.enqueued_at = time.monotonic() if enqueued_at is None else enqueued_at
        self.token_length = token_length
        self.waiters = {'query': 0, 'background': 0}
        self.running = False


class AdaptiveRequestGate:
    def __init__(self):
        self.lock = threading.Lock()
        self.active = {'query': 0, 'background': 0}
        self.target = {'query': 4, 'background': 1}
        self.latency_ms = 0.0

    def acquire(self, workload):
        with self.lock:
            if self.active[workload] >= self.target[workload]:
                return False
            self.active[workload] += 1
            return True

    def release(self, workload, elapsed_ms, queue_depth):
        with self.lock:
            self.active[workload] = max(0, self.active[workload] - 1)
            self.latency_ms = elapsed_ms if self.latency_ms == 0 else self.latency_ms * 0.8 + elapsed_ms * 0.2
            pressured = self.latency_ms >= 2000 or queue_depth >= 64
            recovering = self.latency_ms <= 500 and queue_depth > 0
            if pressured:
                self.target['query'] = max(1, self.target['query'] - 1)
                self.target['background'] = max(1, self.target['background'] - 1)
            elif recovering:
                self.target['query'] = min(4, self.target['query'] + 1)
                self.target['background'] = min(2, self.target['background'] + 1)

    def snapshot(self):
        with self.lock:
            return dict(self.target)


class MicroBatchScheduler:
    def __init__(self, infer, maximum_batch, wait_ms, maximum_pending,
                 measure_lengths=None, maximum_buckets=8, maximum_length_gap=64, bucket_max_wait_ms=50):
        self.infer = infer
        self.maximum_batch = maximum_batch
        self.wait_seconds = wait_ms / 1000
        self.maximum_pending = maximum_pending
        self.measure_lengths = measure_lengths
        self.maximum_buckets = maximum_buckets
        self.maximum_length_gap = maximum_length_gap
        self.bucket_max_wait_seconds = bucket_max_wait_ms / 1000
        self.measured_inputs = 0
        self.measurement_ms = 0.0
        self.input_tokens = 0
        self.padded_tokens = 0
        self.bucket_flushes = 0
        self.queues = {'query': deque(), 'background': deque()}
        self.shared = {}
        self.turn = 0
        self.schedule = ('query', 'query', 'query', 'background')
        self.target_batch = min(2, maximum_batch)
        self.inference_ms = 0.0
        self.queue_wait_ms = 0.0
        self.coalesced = 0
        self.batches = 0
        self.failed_batches = 0
        self.dispatched_by_workload = {'query': 0, 'background': 0}
        self.wait_total_ms = {'query': 0.0, 'background': 0.0}
        self.wait_max_ms = {'query': 0.0, 'background': 0.0}
        self.batch_sizes = {size: 0 for size in range(1, maximum_batch + 1)}
        self.partial_batches = 0
        self.condition = threading.Condition()
        self.thread = threading.Thread(target=self.run, name='embedding-microbatch', daemon=True)
        self.thread.start()

    def queue_depth(self):
        with self.condition:
            return sum(len(queue) for queue in self.queues.values())

    def snapshot(self):
        with self.condition:
            return {'targetBatchSize': self.target_batch,
                    'pendingByWorkload': {kind: len(queue) for kind, queue in self.queues.items()},
                    'inferenceEwmaMs': round(self.inference_ms, 2),
                    'queueWaitEwmaMs': round(self.queue_wait_ms, 2),
                    'coalescedInputs': self.coalesced, 'completedBatches': self.batches,
                    'failedBatches': self.failed_batches,
                    'dispatchedByWorkload': dict(self.dispatched_by_workload),
                    'queueWaitByWorkload': {
                        kind: {'meanMs': round(self.wait_total_ms[kind] / count, 2) if count else None,
                               'maxMs': round(self.wait_max_ms[kind], 2) if count else None}
                        for kind, count in self.dispatched_by_workload.items()},
                    'dispatchedBatchSizeCounts': dict(self.batch_sizes),
                    'partialBatches': self.partial_batches,
                    'lengthBucketingEnabled': self.measure_lengths is not None,
                    'maximumLengthBuckets': self.maximum_buckets,
                    'maximumLengthGap': self.maximum_length_gap,
                    'bucketMaxWaitMs': round(self.bucket_max_wait_seconds * 1000),
                    'lengthMeasuredInputs': self.measured_inputs,
                    'lengthMeasurementMs': round(self.measurement_ms, 2),
                    'attemptedInputTokens': self.input_tokens,
                    'attemptedPaddedTokens': self.padded_tokens,
                    'paddingRatio': round(1 - self.input_tokens / self.padded_tokens, 4) if self.padded_tokens else None,
                    'bucketEarlyFlushes': self.bucket_flushes}

    def submit(self, texts, workload, check_connection):
        check_connection()
        submitted_at = time.monotonic()
        deadline = submitted_at + (5 if workload == 'query' else 30)
        lengths = {}
        if self.measure_lengths:
            with self.condition:
                lengths = {text: self.shared[text].token_length for text in texts if text in self.shared}
                missing = list(dict.fromkeys(text for text in texts if text not in self.shared))
                if self.queue_depth() + len(missing) > self.maximum_pending:
                    raise OverflowError('embedding_queue_full')
            if missing:
                measured_at = time.monotonic()
                measured = self.measure_lengths(missing)
                if len(measured) != len(missing) or any(type(size) is not int or not 1 <= size <= 512 for size in measured):
                    raise RuntimeError('invalid_embedding_lengths')
                lengths.update(zip(missing, measured))
                with self.condition:
                    self.measured_inputs += len(measured)
                    self.measurement_ms += (time.monotonic() - measured_at) * 1000
            check_connection()
            if time.monotonic() >= deadline:
                raise TimeoutError('GPU queue wait expired')
        items = []
        with self.condition:
            missing = set(texts).difference(self.shared)
            if self.queue_depth() + len(missing) > self.maximum_pending:
                raise OverflowError('embedding_queue_full')
            for text in texts:
                item = self.shared.get(text)
                if item is None:
                    item = EmbeddingItem(text, workload, lengths.get(text), submitted_at)
                    self.shared[text] = item
                    self.queues[workload].append(item)
                else:
                    self.coalesced += 1
                item.waiters[workload] += 1
                if workload == 'query' and item.workload != 'query' and not item.running:
                    self.queues[item.workload].remove(item)
                    item.workload = 'query'
                    self.queues['query'].append(item)
                items.append(item)
            self.condition.notify_all()
        vectors = []
        try:
            for item in items:
                while not item.done.wait(0.05):
                    check_connection()
                    if time.monotonic() >= deadline:
                        raise TimeoutError('GPU queue wait expired')
                check_connection()
                if item.error is not None:
                    raise RuntimeError('embedding_batch_failed') from item.error
                vectors.append(item.vector)
            return vectors
        finally:
            with self.condition:
                for item in items:
                    item.waiters[workload] -= 1
                    if item.running or item.done.is_set():
                        continue
                    if not any(item.waiters.values()):
                        self.queues[item.workload].remove(item)
                        self.shared.pop(item.text, None)
                    elif not item.waiters['query'] and item.workload == 'query':
                        self.queues['query'].remove(item)
                        item.workload = 'background'
                        self.queues['background'].append(item)
                self.condition.notify_all()

    def take_item(self, anchor=None):
        background = self.queues['background']
        oldest = min(background, key=lambda item: item.enqueued_at) if background else None
        if oldest and time.monotonic() - oldest.enqueued_at >= 1.0 and self.turn == 0:
            workload = 'background'
            next_turn = 1
        else:
            workload = self.schedule[self.turn]
            next_turn = (self.turn + 1) % len(self.schedule)
            if not self.queues[workload]:
                workload = 'background' if workload == 'query' else 'query'
        queue = self.queues[workload]
        item = min(queue, key=lambda pending: pending.enqueued_at)
        if self.measure_lengths and anchor is not None:
            bucket = (anchor.token_length - 1) // self.maximum_length_gap
            matches = [pending for pending in queue
                       if (pending.token_length - 1) // self.maximum_length_gap == bucket]
            if ((time.monotonic() - item.enqueued_at >= self.bucket_max_wait_seconds
                 and item not in matches) or not matches):
                self.bucket_flushes += 1
                return None
            item = min(matches, key=lambda pending: pending.enqueued_at)
        self.turn = next_turn
        queue.remove(item)
        item.running = True
        return item

    def next_batch(self):
        with self.condition:
            while not self.queue_depth():
                self.condition.wait()
            depth = self.queue_depth()
            wait = min(self.wait_seconds, self.wait_seconds * depth / self.target_batch)
            deadline = time.monotonic() + (0 if self.queue_wait_ms >= 50 else wait)
            while (self.queue_depth() < self.target_batch and not self.queues['query']
                   and time.monotonic() < deadline):
                self.condition.wait(max(0, deadline - time.monotonic()))
            batch = []
            for _ in range(min(self.target_batch, self.queue_depth())):
                item = self.take_item(batch[0] if batch else None)
                if item is None:
                    break
                batch.append(item)
            if batch:
                dispatched_at = time.monotonic()
                for item in batch:
                    wait_ms = (dispatched_at - item.enqueued_at) * 1000
                    self.dispatched_by_workload[item.workload] += 1
                    self.wait_total_ms[item.workload] += wait_ms
                    self.wait_max_ms[item.workload] = max(self.wait_max_ms[item.workload], wait_ms)
                self.batch_sizes[len(batch)] += 1
                if len(batch) < self.target_batch:
                    self.partial_batches += 1
                waited_ms = (dispatched_at - min(item.enqueued_at for item in batch)) * 1000
                self.queue_wait_ms = waited_ms if self.queue_wait_ms == 0 else self.queue_wait_ms * 0.8 + waited_ms * 0.2
                if self.measure_lengths:
                    self.input_tokens += sum(item.token_length for item in batch)
                    self.padded_tokens += len(batch) * max(item.token_length for item in batch)
            return batch

    def run(self):
        while True:
            batch = self.next_batch()
            if not batch:
                continue
            started = time.monotonic()
            failure = None
            try:
                vectors = self.infer([item.text for item in batch])
                if len(vectors) != len(batch):
                    raise RuntimeError('embedding_batch_incomplete')
            except Exception as error:
                failure = error
            finally:
                elapsed_ms = (time.monotonic() - started) * 1000
                with self.condition:
                    self.inference_ms = elapsed_ms if self.inference_ms == 0 else self.inference_ms * 0.8 + elapsed_ms * 0.2
                    if failure or self.inference_ms >= 250:
                        self.target_batch = max(1, self.target_batch // 2)
                    elif self.inference_ms <= 100 and len(batch) == self.target_batch and self.queue_depth():
                        self.target_batch = min(self.maximum_batch, self.target_batch + 1)
                    for index, item in enumerate(batch):
                        item.error = failure
                        if failure is None:
                            item.vector = vectors[index]
                        self.shared.pop(item.text, None)
                        item.done.set()
                    self.batches += 1
                    if failure:
                        self.failed_batches += 1
                    self.condition.notify_all()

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
    gate = InferenceGate()
    request_slots = {'query': threading.BoundedSemaphore(4), 'background': threading.BoundedSemaphore(1)}
    tokenizer_slots = threading.BoundedSemaphore(1)
    tokenizer_lock = threading.Lock()

    def split_lines(prefix, text, max_tokens, overlap):
        lines = text.splitlines(keepends=True)
        chunks, pending = [], []
        for line in lines:
            if len(tokenizer(prefix + line, add_special_tokens=True)['input_ids']) > max_tokens:
                raise ValueError('Transcript line exceeds token budget')
            if pending and len(tokenizer(prefix + ''.join(pending) + line, add_special_tokens=True)['input_ids']) > max_tokens:
                content = prefix + ''.join(pending)
                chunks.append({'text': content, 'tokens': len(tokenizer(content, add_special_tokens=True)['input_ids'])})
                retained = []
                for previous in reversed(pending):
                    if len(tokenizer(previous + ''.join(retained), add_special_tokens=False)['input_ids']) > overlap:
                        break
                    retained.insert(0, previous)
                pending = retained
                while pending and len(tokenizer(prefix + ''.join(pending) + line, add_special_tokens=True)['input_ids']) > max_tokens:
                    pending.pop(0)
            pending.append(line)
        if pending:
            content = prefix + ''.join(pending)
            chunks.append({'text': content, 'tokens': len(tokenizer(content, add_special_tokens=True)['input_ids'])})
        return chunks

    def split_tokens(prefix, text, max_tokens, overlap):
        prefix_count = len(tokenizer(prefix, add_special_tokens=True)['input_ids'])
        budget = max_tokens - prefix_count - 8
        if budget <= overlap:
            raise ValueError('Prefix leaves insufficient token budget')
        encoded = tokenizer(text, add_special_tokens=False, return_offsets_mapping=True)
        offsets = encoded['offset_mapping']
        if not offsets:
            return [{'text': prefix + text, 'tokens': len(tokenizer(prefix + text)['input_ids'])}]
        starts = [offset[0] for offset in offsets]
        chunks = []
        start = 0
        while start < len(offsets):
            end = min(len(offsets), start + budget)
            char_start = 0 if start == 0 else offsets[start][0]
            char_end = len(text) if end == len(offsets) else offsets[end][0]
            if end < len(offsets):
                boundary = max(text.rfind(marker, char_start, char_end) for marker in ('\n', '。', '！', '？', '. ', '! ', '? '))
                if boundary > char_start + (char_end - char_start) // 2:
                    char_end = boundary + 1
                    end = max(start + 1, bisect.bisect_left(starts, char_end))
            while True:
                content = prefix + text[char_start:char_end]
                count = len(tokenizer(content, add_special_tokens=True)['input_ids'])
                if count <= max_tokens:
                    break
                end -= 1
                if end <= start:
                    raise ValueError('Unable to fit token chunk')
                char_end = offsets[end][0]
            chunks.append({'text': content, 'tokens': count})
            if end >= len(offsets):
                break
            start = max(start + 1, end - overlap)
        return chunks

    def infer_batch(texts):
        with tokenizer_lock:
            inputs = tokenizer(texts, padding=True, truncation=True, max_length=512, return_tensors='pt')
        inputs = inputs.to('cuda')
        with torch.inference_mode():
            output = model(**inputs).last_hidden_state[:, 0]
            if output.device.type != 'cuda':
                raise RuntimeError('Inference did not execute on CUDA')
            output = torch.nn.functional.normalize(output, p=2, dim=1)
            if not torch.isfinite(output).all():
                raise RuntimeError('Non-finite vector')
            vectors = output.cpu().tolist()
        del inputs, output
        return vectors

    def measure_lengths(texts):
        with tokenizer_lock:
            encoded = tokenizer(texts, padding=False, truncation=True, max_length=512)
        return [len(ids) for ids in encoded['input_ids']]

    microbatch_enabled = os.environ.get('BOOKWORM_EMBEDDING_MICROBATCH_ENABLED', '').lower() == 'true'
    server_sha256 = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    runtime_fingerprint = os.environ.get('BOOKWORM_EMBEDDING_RUNTIME_FINGERPRINT', '')
    if microbatch_enabled:
        maximum_batch = int(os.environ.get('BOOKWORM_EMBEDDING_MICROBATCH_MAX_BATCH', '8'))
        wait_ms = int(os.environ.get('BOOKWORM_EMBEDDING_MICROBATCH_WAIT_MS', '6'))
        maximum_pending = int(os.environ.get('BOOKWORM_EMBEDDING_MICROBATCH_MAX_PENDING', '128'))
        if not 1 <= maximum_batch <= 8 or not 1 <= wait_ms <= 20 or not 8 <= maximum_pending <= 512:
            raise RuntimeError('Invalid microbatch limits')
        bucketing = os.environ.get('BOOKWORM_EMBEDDING_LENGTH_BUCKETING_ENABLED', '').lower() == 'true'
        maximum_buckets = int(os.environ.get('BOOKWORM_EMBEDDING_LENGTH_MAX_BUCKETS', '8'))
        maximum_length_gap = int(os.environ.get('BOOKWORM_EMBEDDING_LENGTH_MAX_GAP', '64'))
        bucket_max_wait_ms = int(os.environ.get('BOOKWORM_EMBEDDING_LENGTH_MAX_WAIT_MS', '50'))
        if (not 1 <= maximum_buckets <= 16 or not 32 <= maximum_length_gap <= 512
                or maximum_buckets * maximum_length_gap < 512 or not 1 <= bucket_max_wait_ms <= 1000):
            raise RuntimeError('Invalid length bucket limits')
        adaptive_gate = AdaptiveRequestGate()
        microbatch = MicroBatchScheduler(infer_batch, maximum_batch, wait_ms, maximum_pending,
                                        measure_lengths if bucketing else None,
                                        maximum_buckets, maximum_length_gap, bucket_max_wait_ms)
    else:
        adaptive_gate = None
        microbatch = None

    class Handler(BaseHTTPRequestHandler):
        def authorized(self):
            return not token or secrets.compare_digest(self.headers.get('Authorization', ''), 'Bearer ' + token)

        def log_message(self, *_):
            pass

        def check_connection(self):
            readable, _, _ = select.select([self.connection], [], [], 0)
            if readable and not self.connection.recv(1, socket.MSG_PEEK):
                raise ConnectionAbortedError('Client disconnected')

        def send_json(self, status, payload):
            content = json.dumps(payload, ensure_ascii=False).encode('utf-8')
            self.send_response(status)
            self.send_header('Content-Type', 'application/json; charset=utf-8')
            self.send_header('Content-Length', str(len(content)))
            if status in (429, 503):
                self.send_header('Retry-After', '1')
            self.end_headers()
            self.wfile.write(content)

        def do_GET(self):
            if not self.authorized():
                return self.send_json(401, {'error': 'unauthorized'})
            if self.path != '/health':
                return self.send_json(404, {'error': 'not_found'})
            health = {'model': model_id, 'device': str(next(model.parameters()).device),
                      'gpu': torch.cuda.get_device_name(0), 'dimensions': 1024,
                      'cudaMemoryAllocatedBytes': torch.cuda.memory_allocated(0),
                      'cudaMemoryReservedBytes': torch.cuda.memory_reserved(0),
                      'cudaPeakAllocatedBytes': torch.cuda.max_memory_allocated(0),
                      'serverSha256': server_sha256, 'runtimeFingerprint': runtime_fingerprint,
                      'microBatchEnabled': microbatch_enabled,
                      'microBatchQueueDepth': microbatch.queue_depth() if microbatch else 0}
            if adaptive_gate:
                health['adaptiveConcurrencyTarget'] = adaptive_gate.snapshot()
                health['microBatchScheduler'] = microbatch.snapshot()
            self.send_json(200, health)

        def do_POST(self):
            if not self.authorized():
                return self.send_json(401, {'error': 'unauthorized'})
            if self.path not in ('/v1/embeddings', '/v1/chunks', '/v1/token-count'):
                return self.send_json(404, {'error': 'not_found'})
            if self.path == '/v1/token-count':
                return self.token_count_request()
            if self.path == '/v1/chunks':
                return self.chunk_request()
            try:
                length = int(self.headers.get('Content-Length', '0'))
                if length <= 0 or length > 262144:
                    raise ValueError('Invalid request size')
                body = json.loads(self.rfile.read(length))
                if not isinstance(body, dict):
                    raise ValueError('Expected an object')
                texts = body.get('input')
                workload = self.headers.get('X-Embedding-Workload', 'background')
                if (body.get('model') != model_id or body.get('dimensions', 1024) != 1024
                        or workload not in request_slots or (workload == 'query' and len(texts or []) != 1)
                        or not isinstance(texts, list) or not 1 <= len(texts) <= 32
                        or any(not isinstance(text, str) or not text.strip() or len(text) > 16000 for text in texts)):
                    raise ValueError('Invalid model, dimensions or input')
            except (ValueError, TypeError):
                return self.send_json(400, {'error': 'invalid_request'})
            request_started = time.monotonic()
            slots = request_slots[workload]
            admitted = adaptive_gate.acquire(workload) if adaptive_gate else slots.acquire(blocking=False)
            if not admitted:
                return self.send_json(429, {'error': 'busy'})
            try:
                if microbatch:
                    vectors = microbatch.submit(texts, workload, self.check_connection)
                else:
                    vectors = []
                    with torch.inference_mode():
                        for offset in range(0, len(texts), 8):
                            with gate.acquire(workload, self.check_connection):
                                vectors.extend(infer_batch(texts[offset:offset + 8]))
                self.send_json(200, {'model': model_id, 'device': 'cuda:0', 'data': [
                    {'index': index, 'embedding': vector} for index, vector in enumerate(vectors)]})
            except (BrokenPipeError, ConnectionError):
                self.close_connection = True
            except TimeoutError:
                self.send_json(429, {'error': 'queue_timeout'})
            except OverflowError:
                self.send_json(429, {'error': 'microbatch_queue_full'})
            except Exception:
                self.send_json(503, {'error': 'inference_failed'})
            finally:
                if adaptive_gate:
                    adaptive_gate.release(workload, (time.monotonic() - request_started) * 1000,
                                           microbatch.queue_depth())
                else:
                    slots.release()

        def token_count_request(self):
            if not tokenizer_slots.acquire(blocking=False):
                return self.send_json(429, {'error': 'tokenizer_busy'})
            try:
                length = int(self.headers.get('Content-Length', '0'))
                if not 0 < length <= 262144:
                    raise ValueError('Invalid body size')
                body = json.loads(self.rfile.read(length))
                if not isinstance(body, dict):
                    raise ValueError('Expected an object')
                text = body.get('text')
                if (body.get('model') != model_id or not isinstance(text, str)
                        or not text.strip() or len(text) > 64000):
                    raise ValueError('Invalid token count request')
                self.check_connection()
                with tokenizer_lock:
                    count = len(tokenizer(text, add_special_tokens=True, truncation=False)['input_ids'])
                self.send_json(200, {'model': model_id, 'strategy': 'bge-token-count-v1', 'tokens': count})
            except (ValueError, TypeError):
                self.send_json(400, {'error': 'invalid_token_count_request'})
            except (BrokenPipeError, ConnectionError):
                self.close_connection = True
            except Exception:
                self.send_json(503, {'error': 'tokenizer_failed'})
            finally:
                tokenizer_slots.release()

        def chunk_request(self):
            if not tokenizer_slots.acquire(blocking=False):
                return self.send_json(429, {'error': 'tokenizer_busy'})
            try:
                length = int(self.headers.get('Content-Length', '0'))
                if not 0 < length <= 262144:
                    raise ValueError('Invalid body size')
                body = json.loads(self.rfile.read(length))
                if not isinstance(body, dict):
                    raise ValueError('Expected an object')
                text, prefix = body.get('text'), body.get('prefix', '')
                maximum, overlap = body.get('max_tokens', 480), body.get('overlap_tokens', 48)
                preserve_lines = body.get('preserve_lines', False)
                if (body.get('model') != model_id or not isinstance(text, str) or not text.strip()
                        or len(text) > 16000 or not isinstance(prefix, str) or len(prefix) > 2000
                        or type(maximum) is not int or not 128 <= maximum <= 480
                        or type(overlap) is not int or not 0 <= overlap <= 64 or type(preserve_lines) is not bool):
                    raise ValueError('Invalid token chunk request')
                self.check_connection()
                with tokenizer_lock:
                    chunks = (split_lines if preserve_lines else split_tokens)(prefix, text, maximum, overlap)
                self.send_json(200, {'model': model_id, 'strategy': 'bge-offset-v1', 'chunks': chunks})
            except (ValueError, TypeError):
                self.send_json(400, {'error': 'invalid_chunk_request'})
            except (BrokenPipeError, ConnectionError):
                self.close_connection = True
            except Exception:
                self.send_json(503, {'error': 'tokenizer_failed'})
            finally:
                tokenizer_slots.release()

    print(json.dumps({'ready': True, 'port': args.port, 'model': model_id, 'device': 'cuda:0'}), flush=True)
    server = BoundedEmbeddingServer((args.host, args.port), Handler)
    try:
        server.serve_forever()
    finally:
        server.server_close()


if __name__ == '__main__':
    main()

"""Explicitly authorized scheduler checks; deterministic inference substitute, no GPU or model load."""
import ast
from collections import deque
from pathlib import Path
import threading
import time

source = Path(__file__).resolve().parents[1] / 'local-embedding/server.py'
tree = ast.parse(source.read_text(encoding='utf-8'))
names = {'EmbeddingItem', 'AdaptiveRequestGate', 'MicroBatchScheduler'}
selected = ast.Module(body=[node for node in tree.body if isinstance(node, ast.ClassDef) and node.name in names], type_ignores=[])
namespace = {'deque': deque, 'threading': threading, 'time': time}
exec(compile(selected, str(source), 'exec'), namespace)
Item = namespace['EmbeddingItem']
Scheduler = namespace['MicroBatchScheduler']
Gate = namespace['AdaptiveRequestGate']
passed = 0


def check(valid, name):
    global passed
    if not valid:
        raise AssertionError(name)
    passed += 1
    print('PASS ' + name)


def fixture():
    scheduler = Scheduler.__new__(Scheduler)
    scheduler.queues = {'query': deque(), 'background': deque()}
    scheduler.turn = 0
    scheduler.schedule = ('query', 'query', 'query', 'background')
    scheduler.measure_lengths = None
    scheduler.maximum_length_gap = 64
    scheduler.bucket_max_wait_seconds = 0.05
    scheduler.bucket_flushes = 0
    return scheduler


scheduler = fixture()
for index in range(4):
    scheduler.queues['query'].append(Item('q' + str(index), 'query'))
    scheduler.queues['background'].append(Item('b' + str(index), 'background'))
workloads = [scheduler.take_item().workload for _ in range(8)]
check(workloads.count('background') >= 2 and workloads.count('query') >= 4, 'weighted-round-progresses-query-and-background')
scheduler = fixture()
scheduler.queues['query'].append(Item('query', 'query'))
scheduler.queues['background'].append(Item('aged', 'background', enqueued_at=time.monotonic() - 2))
check(scheduler.take_item().text == 'aged', 'aged-background-task-gets-turn')
scheduler = fixture()
scheduler.measure_lengths = len
scheduler.queues['query'].extend([Item('old-long', 'query', 400, time.monotonic() - 0.2), Item('new-short', 'query', 20)])
check(scheduler.take_item(Item('anchor', 'query', 24)) is None, 'old-incompatible-length-flushes-bucket')
check(scheduler.take_item().text == 'old-long', 'bucket-flush-does-not-starve-oldest')
scheduler = fixture()
scheduler.measure_lengths = len
scheduler.queues['query'].extend([Item('short-a', 'query', 20), Item('long', 'query', 400), Item('short-b', 'query', 40)])
anchor = scheduler.take_item()
check(scheduler.take_item(anchor).text == 'short-b', 'compatible-token-lengths-group-together')
check(scheduler.take_item().text == 'long', 'remaining-length-bucket-still-progresses')

gate = Gate()
for _ in range(10):
    gate.release('query', 5000, 100)
check(gate.snapshot() == {'query': 1, 'background': 1}, 'adaptive-pressure-respects-minimum')
for _ in range(100):
    gate.release('query', 10, 1)
check(gate.snapshot() == {'query': 4, 'background': 2}, 'adaptive-recovery-respects-maximum')
check(all(gate.acquire('query') for _ in range(4)) and not gate.acquire('query'), 'query-admission-is-bounded')

entered = threading.Event()
release = threading.Event()
calls = []


def infer(texts):
    calls.append(list(texts))
    entered.set()
    if not release.wait(3):
        raise TimeoutError('fixture deadline')
    return [[float(len(text))] for text in texts]


scheduler = Scheduler(infer, 4, 10, 16)
results = {}
failures = []


def submit(name, texts):
    try:
        results[name] = scheduler.submit(texts, 'query', lambda: None)
    except Exception as failure:
        failures.append(type(failure).__name__)


first = threading.Thread(target=submit, args=('first', ['alpha', 'alpha']))
first.start()
check(entered.wait(3), 'deterministic-inference-dispatched')
second = threading.Thread(target=submit, args=('second', ['alpha']))
second.start()
deadline = time.monotonic() + 3
while scheduler.snapshot()['coalescedInputs'] < 2 and time.monotonic() < deadline:
    time.sleep(0.005)
release.set()
first.join(3)
second.join(3)
check(not first.is_alive() and not second.is_alive() and not failures, 'shared-microbatch-callers-complete')
check(calls == [['alpha']], 'duplicate-inputs-use-one-inference-item')
check(results == {'first': [[5.0], [5.0]], 'second': [[5.0]]}, 'shared-results-preserve-input-order-and-multiplicity')
print('PASSED=' + str(passed))
print('Scope: source scheduler with deterministic inference substitute; no model, GPU, network or new container.')

import hashlib
import math
from pathlib import Path
import sys

import numpy as np
from scipy.ndimage import gaussian_filter1d, median_filter
from scipy.signal import fftconvolve, find_peaks, stft

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'downloads/netease/tools/python-packages'))
import miniaudio


def analyze(filename, duration_ms):
    filename = Path(filename)
    with filename.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    sample_rate, hop = 22050, 256
    decoded = miniaudio.decode(filename.read_bytes(), output_format=miniaudio.SampleFormat.FLOAT32,
                              nchannels=1, sample_rate=sample_rate)
    samples = np.asarray(decoded.samples, dtype=np.float32)
    if abs(len(samples) / sample_rate * 1000 - duration_ms) > 2000:
        raise ValueError('Local duration differs from current media duration')
    frequencies, times, spectrum = stft(samples, fs=sample_rate, nperseg=1024, noverlap=1024-hop, boundary=None, padded=False)
    amplitude = np.log1p(100 * np.abs(spectrum[(frequencies >= 40) & (frequencies <= 8000)]))
    flux = np.maximum(np.diff(amplitude, axis=1), 0).mean(axis=0)
    times = times[1:]
    envelope = gaussian_filter1d(np.maximum(flux-median_filter(flux, size=43, mode='nearest'), 0), 1)
    if not np.any(envelope > 0):
        raise ValueError('No usable onset signal; uniform artificial beats were not generated')
    centered = envelope-envelope.mean()
    correlation = fftconvolve(centered, centered[::-1], mode='full')[len(centered)-1:]
    low, high = math.ceil(60/190*sample_rate/hop), math.floor(60/70*sample_rate/hop)
    lag = low + int(np.argmax(correlation[low:high+1]))
    fraction = 0.0
    if 0 < lag < len(correlation)-1:
        denominator = correlation[lag-1]-2*correlation[lag]+correlation[lag+1]
        if denominator:
            fraction = float(np.clip(.5*(correlation[lag-1]-correlation[lag+1])/denominator, -.5, .5))
    period = (lag+fraction)*hop/sample_rate
    peaks, _ = find_peaks(envelope, distance=round(.18*sample_rate/hop),
                           prominence=float(np.quantile(envelope[envelope > 0], .55))*.45)
    if len(peaks) < 8:
        raise ValueError('Insufficient onsets for beat tracking')
    peak_times = times[peaks]
    strength = .5+np.minimum(envelope[peaks]/max(float(np.quantile(envelope[peaks], .85)), 1e-9), 1.5)
    scores, previous = strength.copy(), np.full(len(peaks), -1, dtype=int)
    for current in range(len(peaks)):
        start = int(np.searchsorted(peak_times, peak_times[current]-2.4*period))
        stop = int(np.searchsorted(peak_times, peak_times[current]-.7*period, side='right'))
        choices = np.arange(start, min(stop, current))
        if not len(choices):
            continue
        gaps = peak_times[current]-peak_times[choices]
        multiples = np.clip(np.rint(gaps/period), 1, 2)
        values = scores[choices] - 20*np.log(gaps/(multiples*period))**2 - .4*(multiples-1)
        best = int(np.argmax(values))
        if values[best] > 0:
            scores[current] += values[best]
            previous[current] = choices[best]
    ending, indices = int(np.argmax(scores)), []
    while ending >= 0:
        indices.append(ending)
        ending = previous[ending]
    beats = peak_times[list(reversed(indices))]
    beats = beats[(beats >= 0) & (beats*1000 < duration_ms-100)]
    if len(beats) < 8:
        raise ValueError('Insufficient tracked beats')
    return {'audioSha256': digest, 'durationMs': duration_ms, 'estimatedBpm': round(60/period, 2),
            'periodicity': round(float(correlation[lag]/max(correlation[0], 1e-9)), 4),
            'algorithm': 'positive-log-spectral-flux + autocorrelation + onset-path-dynamic-programming',
            'beatCount': len(beats), 'cueTimesMs': sorted({round(float(value)*1000) for value in beats[::4]}),
            'textKind': 'original-demo-not-song-lyrics', 'text': '嘟嘟嘟嘟'}


def lrc(title, analysis):
    duration = analysis['durationMs']
    metadata_title = title.replace(chr(10), ' ').replace(chr(13), ' ').replace('[', '［').replace(']', '］')
    lines = [f'[ti:{metadata_title}]', '[by:原创嘟声节拍演示，非原歌词]',
             f'[length:{duration//60000:02d}:{duration//1000%60:02d}.{duration%1000:03d}]']
    lines.extend(f'[{value//60000:02d}:{value//1000%60:02d}.{value%1000:03d}]嘟嘟嘟嘟' for value in analysis['cueTimesMs'])
    return '\n'.join(lines)+'\n'

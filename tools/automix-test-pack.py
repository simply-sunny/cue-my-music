
import math, random, struct, subprocess, sys, wave, os, zipfile, json
RATE = 44100
OUT = sys.argv[1]
random.seed(7)
NOTE = {'C':0,'C#':1,'D':2,'D#':3,'E':4,'F':5,'F#':6,'G':7,'G#':8,'A':9,'A#':10,'B':11}
def freq(name, octave):
    return 440.0 * 2 ** ((NOTE[name] + 12 * (octave - 4) - 9) / 12)
SONGS = [
    ('Test A 120 8A',  120.0, 'A', 'minor', 0.40, 40),
    ('Test B 124 8A',  124.0, 'A', 'minor', 0.25, 40),
    ('Test C 90 2B',    90.0, 'F#', 'major', 0.50, 40),
    ('Test D 128 8B',  128.0, 'C', 'major', 0.30, 40),
]
def triad(root, kind):
    r = NOTE[root]
    third = 3 if kind == 'minor' else 4
    names = list(NOTE.keys())
    return [names[(r) % 12], names[(r + third) % 12], names[(r + 7) % 12]]
def make(title, bpm, root, kind, offset, seconds):
    n = int(seconds * RATE)
    buf = [0.0] * n
    beat = 60.0 / bpm
    chord = triad(root, kind)
    # pad: sustained chord, octave 3 and 4
    for name in chord:
        for octave, amp in ((3, 0.05), (4, 0.035)):
            f = freq(name, octave)
            for i in range(0, n):
                buf[i] += amp * math.sin(2 * math.pi * f * i / RATE)
    # bass line on the root every beat
    t = offset; k = 0
    while t < seconds:
        s = int(t * RATE)
        # kick on every beat
        for i in range(int(0.22 * RATE)):
            if s + i >= n: break
            x = i / RATE
            ph = 2 * math.pi * (50 * x + 45 * (1 - math.exp(-x * 30)) / 30)
            buf[s + i] += 0.8 * math.sin(ph) * math.exp(-x * 14)
        # bass note on beats 2 and 4
        if k % 2 == 1:
            f = freq(root, 2)
            for i in range(int(beat * 0.7 * RATE)):
                if s + i >= n: break
                buf[s + i] += 0.25 * math.sin(2 * math.pi * f * i / RATE) * math.exp(-i / RATE * 4)
        # off-beat hat
        h = int((t + beat / 2) * RATE)
        for i in range(int(0.04 * RATE)):
            if h + i >= n: break
            buf[h + i] += 0.12 * (random.random() - 0.5) * math.exp(-i / (0.008 * RATE))
        # arpeggio note each beat, from the chord
        f = freq(chord[k % 3], 5)
        for i in range(int(beat * 0.5 * RATE)):
            if s + i >= n: break
            buf[s + i] += 0.07 * math.sin(2 * math.pi * f * i / RATE) * math.exp(-i / RATE * 6)
        t += beat; k += 1
    # fade in/out
    fade = int(0.5 * RATE)
    for i in range(fade):
        buf[i] *= i / fade; buf[n - 1 - i] *= i / fade
    peak = max(abs(x) for x in buf) or 1
    return [x / peak * 0.8 for x in buf]
tmp = OUT + '_tmp'; os.makedirs(tmp, exist_ok=True)
music = os.path.join(tmp, 'assets', 'cmmtest', 'sounds', 'music'); os.makedirs(music, exist_ok=True)
for title, bpm, root, kind, offset, seconds in SONGS:
    samples = make(title, bpm, root, kind, offset, seconds)
    wav = os.path.join(tmp, title.replace(' ', '_') + '.wav')
    with wave.open(wav, 'wb') as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(RATE)
        data = b''.join(struct.pack('<hh', int(x * 32767), int(x * 32767)) for x in samples)
        w.writeframes(data)
    ogg = os.path.join(music, title.replace(' ', '_').lower() + '.ogg')
    subprocess.run(['ffmpeg', '-nostdin', '-y', '-loglevel', 'error', '-i', wav, '-c:a', 'vorbis', '-strict', '-2', '-b:a', '160k', ogg], check=True)
    os.remove(wav)
    print(title, bpm, root, kind, 'offset', offset)
names = [{"name": "cmmtest:music/" + t[0].replace(' ', '_').lower(), "stream": True} for t in SONGS]
json.dump({"music.library": {"sounds": names}}, open(os.path.join(tmp, 'assets', 'cmmtest', 'sounds.json'), 'w'))
json.dump({"pack": {"pack_format": 999, "min_format": 18, "max_format": 999, "supported_formats": {"min_inclusive": 18, "max_inclusive": 999}, "description": "Automix test songs. Synthesized, silent in vanilla: no track pool lists them."}}, open(os.path.join(tmp, 'pack.mcmeta'), 'w'))
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as z:
    for dirpath, _, files in os.walk(tmp):
        for f in files:
            full = os.path.join(dirpath, f); z.write(full, os.path.relpath(full, tmp))
print('wrote', OUT)

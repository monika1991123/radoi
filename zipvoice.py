"""Render yesterday's issue offline. Only load the model if work remains."""
import datetime as dt
import json
import os
from pathlib import Path
import re
import shutil
import wave
import speech

MODEL = Path(os.environ.get('ZIP_MODEL', '../radiozip/sherpa-onnx-zipvoice-distill-int8-zh-en-emilia')).resolve()
SPEED = (1,1.01,.99,.98,.97,.97,.98,.95,.99,1.01,1.01,.98,1.02,1.02,.98)
GAP = (0,320,455,230,350,335,245,460,365,245,290,260,435,320,540)

def phrases(line):
    for sentence in re.findall(r'[^。！？；]+[。！？；]?',line):
        while len(sentence)>30:
            cut=max(sentence.rfind(c,10,30) for c in '，、：, ')+1 or 28
            yield sentence[:cut]
            sentence=sentence[cut:]
        if sentence.strip():
            yield sentence.strip()

def load():
    import sherpa_onnx as s
    import numpy as np
    z=s.OfflineTtsZipvoiceModelConfig()
    for name,file in dict(tokens='tokens.txt',encoder='encoder.int8.onnx',
                          decoder='decoder.int8.onnx',vocoder='vocos.onnx',
                          lexicon='lexicon.txt',data_dir='espeak-ng-data').items():
        setattr(z,name,str(MODEL/file))
    with wave.open(str(MODEL/'short.wav')) as w:
        if w.getparams()[:3]!=(1,2,24000) or not 78000<w.getnframes()<80500:
            raise ValueError('reference format')
        ref=(np.frombuffer(w.readframes(w.getnframes()),'<i2')/32768).tolist()
    prompt=(MODEL/'prompt.txt').read_text().strip()
    model=s.OfflineTtsModelConfig(zipvoice=z,num_threads=1)
    t=s.OfflineTts(s.OfflineTtsConfig(model=model))
    return lambda text,speed:t.generate(text,prompt,ref,24000,speed,4)

def render(generate,line,offset=0):
    import lameenc
    import numpy as np
    parts=[np.zeros(3600)]
    prev=0
    for i,text in enumerate(phrases(line)):
        k=(offset+i)%len(SPEED)
        y=generate(text,SPEED[k])
        x=np.array(y.samples,dtype=float)
        if y.sample_rate!=24000 or not 2400<len(x)<360000 or not np.isfinite(x).all():
            raise ValueError('invalid output')
        env=np.sqrt(np.mean(x[:len(x)//240*240].reshape(-1,240)**2,axis=1))
        idx=np.where(env>.006)[0]
        if not len(idx):raise ValueError('silence')
        x*=min(1.22,max(.83,.10/np.sqrt(np.mean(x*x))))
        x[:120]*=np.linspace(0,1,120)
        x[-144:]*=np.linspace(1,0,144)
        gap=max(0,24*(GAP[k] or 320)-idx[0]*240-prev) if i else 0
        parts.extend([np.zeros(gap),x])
        prev=len(x)-(idx[-1]+1)*240
    if len(parts)==1:raise ValueError('empty')
    a=np.concatenate(parts+[np.zeros(12000)])
    if len(a)>115*24000:raise ValueError('too long')
    encoder=lameenc.Encoder()
    encoder.set_channels(1)
    encoder.set_in_sample_rate(24000)
    encoder.set_bit_rate(128 if len(a)<68*24000 else 64)
    data=bytes(encoder.encode((a*(.88*32767/max(abs(a)))).astype('<i2').tobytes())+encoder.flush())
    if not 500<len(data)<=1100000:raise ValueError('size')
    return data

def run():
    day=dt.datetime.now(dt.timezone(dt.timedelta(hours=8))).date()-dt.timedelta(days=1)
    path=speech.ROOT/'cache'/f'issue-{day}.json'
    if speech.selected()!='3' or not path.is_file():return
    issue=json.loads(path.read_text())
    rev=issue['revision']
    if not issue['complete'] or not re.fullmatch('[0-9a-f]{20}',rev):return
    generate=None
    for i,line in enumerate(speech.lines(issue)):
        target=speech.clip(rev,'3',i)
        if target.exists():continue
        if speech.selected()!='3' or json.loads(path.read_text())['revision']!=rev:break
        if shutil.disk_usage(path).free<180*1024**2:break
        generate=generate or load()
        try:
            speech.atomic(target,render(generate,line,i))
            print('ready',day,i,flush=True)
        except ValueError:
            print('invalid audio',i,flush=True)

if __name__=='__main__':
    os.umask(0o077)
    run()

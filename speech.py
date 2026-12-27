"""Volcengine Seed TTS 2.0. Text comes only from cached articles or a fixed sample."""
import http.client,base64,uuid,json,re,time,os,datetime as dt
from pathlib import Path
ROOT=Path(__file__).resolve().parent
VOICES={'1':'zh_female_wenroushunv_uranus_bigtts','2':'zh_male_cixingjieshuonan_uranus_bigtts'}
SAMPLE='早上好，欢迎收听晨听。这是豆包合成的主播声音。一起听听今天的新闻吧。'

class VoiceError(Exception):pass

def synth(key,speaker,text):
    if speaker not in VOICES or not 1<=len(text)<=600:raise VoiceError('FORMAT')
    payload={'user':{'uid':'morning-radio'},'req_params':{'text':text,'speaker':VOICES[speaker],'audio_params':{'format':'mp3','sample_rate':24000,'bit_rate':64000}}}
    conn=http.client.HTTPSConnection('openspeech.bytedance.com',timeout=18)
    try:
        conn.request('POST','/api/v3/tts/unidirectional',json.dumps(payload,ensure_ascii=False).encode(),
             {'X-Api-Key':key,'X-Api-Resource-Id':'seed-tts-2.0','X-Api-Request-Id':str(uuid.uuid4()),'Content-Type':'application/json'})
        resp=conn.getresponse()
        if resp.status in (401,403):raise VoiceError('INVALID')
        if resp.status!=200:raise VoiceError('UPSTREAM')
        out=bytearray()
        for _ in range(2048):
            raw=resp.readline(1500000)
            if not raw:break
            if not raw.strip():continue
            row=json.loads(raw)
            code=row.get('code')
            if code not in (0,20000000):raise VoiceError('UPSTREAM')
            if row.get('data'):out.extend(base64.b64decode(row['data'],validate=True))
            if len(out)>1100000:raise VoiceError('UPSTREAM')
            if code==20000000:
                if len(out)<500 or not (out.startswith(b'ID3') or (out[0]==255 and out[1]&224==224)):break
                return bytes(out)
        raise VoiceError('UPSTREAM')
    finally:conn.close()

def validate(key):
    try:synth(key,'1',SAMPLE);return 'OK'
    except VoiceError as exc:return str(exc)
    except Exception:return 'UPSTREAM'

def selected():
    try:value=(ROOT/'voice.choice').read_text().strip()
    except FileNotFoundError:return '3'
    except OSError:return '0'
    return value if value in (*VOICES,'3') else '0'

def atomic(path,data):
    tmp=path.with_name(path.name+'.'+uuid.uuid4().hex+'.part')
    try:
        tmp.write_bytes(data)
        tmp.replace(path)
    finally:tmp.unlink(missing_ok=True)

def manage(command,owner):
    if not owner:return 'DENIED'
    key=ROOT/'doubao.key'
    if command=='voice-status':return 'VOICE'+selected() if selected() in ('0','3') or key.is_file() else 'EMPTY'
    if not re.fullmatch(r'voice-(use [0123]|try [12])',command):return 'DENIED'
    speaker=command[-1]
    if speaker in VOICES and not key.is_file():return 'EMPTY'
    if command.startswith('voice-use'):
        atomic(ROOT/'voice.choice',speaker.encode())
        return 'VOICE'+speaker
    try:return base64.b64encode(synth(key.read_bytes().strip(),speaker,SAMPLE)).decode()
    except Exception:return 'UPSTREAM'

def lines(issue):
    yield '早上好，这里是晨听。祝你今天心情愉快。以下是人工智能合成语音。'
    yield issue['date']+'，'+issue['mode']+'，共'+str(len(issue['items']))+'条。'
    last=''
    for x in issue['items']:
        yield (x['category']+'。' if x['category']!=last else '')+x['title']+'。'+x['summary']
        last=x['category']

def clip(revision,voice,index):
    return ROOT/'cache'/f'voice-{revision}-{voice}-{index}.mp3'

def segment(command):
    m=re.fullmatch(r'audio ([a-f0-9]{20}) ([123]) ([0-9]|1[0-9]|2[0-5])',command)
    if not m:return None
    f=clip(*m.groups())
    if not f.is_file() or f.is_symlink() or f.stat().st_size>1100000:return None
    return f.read_bytes()

def annotate(issue):
    v=selected()
    issue['voice']=v
    if v!='0' and issue.get('revision'):
        issue['segments']=[i for i,_ in enumerate(lines(issue)) if clip(issue['revision'],v,i).is_file()]
    return issue

def render(issue,v,key):
    for i,line in enumerate(lines(issue)):
        if v!=selected():break
        p=clip(issue['revision'],v,i)
        if p.exists():continue
        audio=synth(key,v,line)
        atomic(p,audio)
        time.sleep(.3)

def worker(today):
    state=None;tries=0
    while True:
        try:
            cache=ROOT/'cache'
            for f in cache.glob('voice-*.mp3'):
                if time.time()-f.stat().st_mtime>3*86400:f.unlink(missing_ok=True)
            v=selected()
            if v in VOICES:
                day=today()-dt.timedelta(days=1)
                issue=json.loads((cache/f'issue-{day}.json').read_text())
                key=ROOT/'doubao.key'
                tag=(v,issue.get('revision'),key.stat().st_mtime_ns)
                if tag!=state:state=tag;tries=0
                if tries<3 and tag[1] and issue['items'] and all(x['summary'] for x in issue['items']):
                    tries+=1
                    render(issue,v,key.read_bytes().strip())
                    tries=3
                    print('speech ready',day,v,flush=True)
        except Exception as exc:
            print('speech unavailable',type(exc).__name__,flush=True)
            time.sleep(45)
        time.sleep(12)

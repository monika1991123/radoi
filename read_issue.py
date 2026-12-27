"""OpenSSH forced command. Never use SSH_ORIGINAL_COMMAND as shell input."""
import base64, os, re, sys, http.client, json, signal, tempfile, fcntl
from pathlib import Path

ROOT=Path(__file__).resolve().parent

def validate(key):
    conn=http.client.HTTPSConnection('api.deepseek.com',timeout=7)
    try:
        conn.request('GET','/models',headers={'Authorization':b'Bearer '+key})
        response=conn.getresponse()
        if response.status in (401,403):return 'INVALID'
        if response.status==429:return 'BUSY'
        if response.status!=200:return 'UPSTREAM'
        data=json.loads(response.read(65537))
        if not any(row.get('id')=='deepseek-flash' for row in data['data']):return 'MODEL'
        return 'OK'
    finally:
        conn.close()

def configure(stream,voice=False):
    target=ROOT/('doubao.key' if voice else 'deepseek.key')
    try:
        key=stream.readline(258)
        if not re.fullmatch(rb'[a-zA-Z0-9_-]{16,256}\n',key):return 'FORMAT'
        key=key[:-1]
        with (ROOT/'tmp'/'configure.lock').open('a') as lock:
            fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
            try:result=speech.validate(key) if voice else validate(key)
            except Exception:return 'UPSTREAM'
            if result!='OK':return result
            if target.is_symlink():return 'STORAGE'
            if target.exists() and target.read_bytes().strip()==key and target.stat().st_mode&0o777==0o600:return 'UNCHANGED'
            fd,name=tempfile.mkstemp(dir=ROOT/'tmp',prefix='key-')
            try:
                with os.fdopen(fd,'wb') as f:
                    os.fchmod(f.fileno(),0o600)
                    f.write(key)
                    f.flush()
                    os.fsync(f.fileno())
                os.replace(name,target)
            finally:
                Path(name).unlink(missing_ok=True)
            return 'SAVED'
    except BlockingIOError:return 'BUSY'
    except Exception:return 'STORAGE'

def control(command,owner,stream):
    if not owner:return 'DENIED'
    if command=='voice-set':return configure(stream,True)
    if command.startswith('voice-'):return speech.manage(command,owner)
    if command=='key-status':
        path=ROOT/'deepseek.key'
        return 'PRESENT' if path.is_file() and path.stat().st_size else 'EMPTY'
    if command=='key-set':return configure(stream)
    return 'DENIED'

def release(command):
    store=ROOT/'releases'
    info=(store/'current').read_text().strip()
    match=re.fullmatch(r'[1-9][0-9]{0,8} [0-9][0-9.]{0,24} ([1-9][0-9]{0,7}) ([a-f0-9]{64})',info)
    if not match:return 2
    size,digest=match.groups()
    apk=store/(digest+'.apk')
    if int(size)>16*1024*1024 or apk.is_symlink() or apk.stat().st_size!=int(size):return 3
    if command=='release-info':
        print(info)
        return 0
    if command!='release-apk '+digest:return 2
    with apk.open('rb') as f:
        while True:
            buf=f.read(65536)
            if not buf:break
            sys.stdout.buffer.write(buf)
    return 0

def main():
    day=os.environ.get('SSH_ORIGINAL_COMMAND','')
    if day=='release-info' or day.startswith('release-apk '):return release(day)
    if day.startswith(('audio ','voice-')):
        global speech
        sys.path.insert(0,str(Path(__file__).resolve().parent))
        import speech
        if day.startswith('audio '):
            audio=speech.segment(day)
            if not audio:return 2
            sys.stdout.buffer.write(base64.b64encode(audio))
            return 0
    if day in ('key-status','key-set') or day.startswith('voice-'):
        signal.alarm(25 if day.startswith('voice-') else 15)
        owner=sys.argv[1:]==['--owner']
        if day in ('key-set','voice-set') and owner:print('READY',flush=True)
        print(control(day,owner,sys.stdin.buffer))
        return 0
    if not re.fullmatch(r'20[0-9]{2}-[0-9]{2}-[0-9]{2}',day):return 2
    token=(ROOT/'token').read_text().strip()
    conn=http.client.HTTPConnection('127.0.0.1',18705,timeout=3)
    try:
        conn.request('GET','/'+day,headers={'Authorization':'Bearer '+token})
        response=conn.getresponse()
        if response.status!=200:return 3
        body=response.read(400001)
        if not 0<len(body)<=400000:return 4
        sys.stdout.buffer.write(body)
        return 0
    finally:
        conn.close()

if __name__=='__main__':
    try:sys.exit(main())
    except Exception:sys.exit(1)

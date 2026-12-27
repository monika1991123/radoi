"""Publish only an aligned, verified, strictly newer private build."""
import fcntl,hashlib,os,re,subprocess,tempfile
from pathlib import Path

CERT='d55e6b2bca2fb62ac575d444bd898afcf0d5189322c7bd5001de3ed7479f260b'
STORE=Path('releases')
def output(*args):
    return subprocess.check_output(args,text=True)
def inspect(path):
    output('zipalign','-c','4',str(path))
    log=output('java','-jar','android-14/lib/apksigner.jar','verify','--verbose','--print-certs',str(path))
    if ('Number of signers: 1' not in log.splitlines() or
        'Signer #1 certificate SHA-256 digest: '+CERT not in log.splitlines() or
        not all('Verified using v%d scheme (APK Signature Scheme v%d): true'%(v,v) in log.splitlines() for v in [2,3])):
        raise ValueError('签名验证失败')
    match=re.match(r"package: name='cn\.chen\.radio' versionCode='([1-9][0-9]{0,8})' versionName='([0-9][0-9.]{0,24})'",output('aapt','dump','badging',str(path)))
    if not match:raise ValueError('包名或版本错误')
    return match.groups()
def publish(package):
    STORE.mkdir(mode=0o700,exist_ok=True)
    if not 0<package.stat().st_size<=16*1024*1024:raise ValueError('文件大小错误')
    with (STORE/'lock').open('a') as lock, tempfile.TemporaryDirectory(dir=STORE) as work:
        fcntl.flock(lock,fcntl.LOCK_EX)
        tmp=Path(work)/'build.apk'
        data=package.read_bytes()
        digest=hashlib.sha256(data).hexdigest()
        tmp.write_bytes(data)
        code,name=inspect(tmp)
        info=f'{code} {name} {len(data)} {digest}\n'
        current=STORE/'current'
        if current.exists():
            previous=current.read_text()
            if previous!=info and int(previous.split()[0])>=int(code):raise ValueError('版本号必须递增')
        os.replace(tmp,STORE/(digest+'.apk'))
        new=Path(work)/'info'
        new.write_text(info)
        os.replace(new,current)
        print('已发布',info.strip())
if __name__=='__main__':publish(Path('MorningRadio.apk'))

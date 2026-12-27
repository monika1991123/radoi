"""Run manually as ec2-user over an already trusted SSH session."""
import tempfile, stat
import base64, hashlib, os, re, sys, fcntl
from pathlib import Path
ROOT=Path(__file__).resolve().parent
HOST=Path('/etc/ssh/ssh_host_ecdsa_key.pub')
AUTH=Path('/home/ec2-user/.ssh/authorized_keys')

class PairError(ValueError):
    pass

def check_account():
    attrs=AUTH.lstat()
    if os.getuid()!=attrs.st_uid:
        raise PairError('请以 ec2-user 本人登录操作，不要使用 sudo。')
    if not stat.S_ISREG(attrs.st_mode) or attrs.st_nlink!=1:
        raise PairError('SSH 授权文件不是独立普通文件，请先检查文件类型。')

def confirm(prompt):
    if input(prompt)=='yes':return True
    print('已取消，未更改授权。只有输入小写 yes 并回车才会确认。')
    return False

def entry(key):
    if not re.fullmatch('[A-Za-z0-9+/]{360,410}={0,2}',key):raise ValueError()
    raw=base64.b64decode(key,validate=True)
    prefix=bytes.fromhex('000000077373682d727361000000030100010000010100')
    if len(raw)!=len(prefix)+256 or not raw.startswith(prefix) or raw[len(prefix)]<128:raise ValueError()
    tag='morning-radio-'+hashlib.sha256(raw).hexdigest()[:16]
    return f'restrict,command="/usr/bin/python3 -I -B {ROOT}/read_issue.py" ssh-rsa {key} {tag}',tag

def main():
    check_account()
    addr=input('第 1 步，输入手机可达的 VPS 域名或 IPv4（仅地址，SSH 端口 22） ').strip()
    if not re.fullmatch('[A-Za-z0-9][A-Za-z0-9.-]{0,252}',addr):raise PairError('地址格式不正确，请只输入域名或 IPv4，不含用户名、协议或端口。')
    hostkey=HOST.read_text().split()
    if len(hostkey)<2 or hostkey[0]!='ecdsa-sha2-nistp256':
        raise PairError('无法读取兼容的 SSH 主机公钥，请联系管理员。')
    key=input('第 2 步，粘贴手机“复制本机公钥”得到的整段长文本（不要输入设备编号） ').strip()
    try:line,tag=entry(key)
    except ValueError:raise PairError('手机公钥格式不正确，请重新复制并完整粘贴剪贴板内容。') from None
    print('请和手机核对设备编号',tag)
    if not confirm('第 3 步，编号一致请键入 yes 确认配对 '):return
    with AUTH.open('r+b') as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        if not os.path.samestat(os.fstat(f.fileno()),AUTH.stat()):raise PairError('授权文件已变化，请重试。')
        f.seek(0)
        data=f.read()
        owner=line.replace('read_issue.py"', 'read_issue.py --owner"')
        if line.encode() not in data.splitlines() and owner.encode() not in data.splitlines():
            if key.encode() in data:raise PairError('同一公钥已用于其他授权，请联系管理员检查，未追加记录。')
            f.write((b'\n' if data and not data.endswith(b'\n') else b'')+line.encode()+b'\n')
            f.flush()
    if owner.encode() not in data.splitlines():
        print('仅取稿无需其他操作。若需管理 DeepSeek，请在取稿成功后运行 python3 -I pair.py --owner 并输入上述设备编号。')
    print('设备已配对。请复制下一整行到手机配对框，点“保存配对并获取”。')
    print(addr+' '+hostkey[1])

def permission(grant):
    # Match only a complete, project-generated forced command and public key.
    check_account()
    tag=input('输入已配对手机屏幕显示的完整设备编号（morning-radio- 加 16 位小写十六进制字符） ').strip()
    if not re.fullmatch('morning-radio-[a-f0-9]{16}',tag):raise PairError('设备编号格式有误。请照抄手机显示的完整编号，不要粘贴剪贴板中的公钥。')
    with AUTH.open('rb') as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        before=os.fstat(f.fileno())
        if not stat.S_ISREG(before.st_mode) or before.st_nlink!=1:raise ValueError()
        data=f.read()
        matches=[line for line in data.splitlines() if line.endswith(b' '+tag.encode())]
        if not matches:
            raise PairError('未找到该编号的基础配对记录。仅复制公钥不会配对。请先运行 python3 -I pair.py，依次输入 VPS 地址、手机公钥、yes，再把返回的整行粘贴到手机并保存。')
        if len(matches)>1:raise PairError('设备编号重复，请先由管理员核对记录。')
        key=matches[0].split()[-2].decode('ascii')
        plain,derived=entry(key)
        owner=plain.replace('read_issue.py"', 'read_issue.py --owner"')
        old,new=(plain,owner) if grant else (owner,plain)
        if derived!=tag or matches[0] not in (plain.encode(),owner.encode()) or data.count(key.encode())!=1:
            raise PairError('该编号的授权记录与晨听限制不一致或公钥重复，请联系管理员检查。')
        if matches[0]==new.encode():
            print('该设备已经是管理设备，无需更新。' if grant else '该设备已经是只读设备，无需更新。')
            return
        if grant and b'read_issue.py --owner"' in data:
            raise PairError('已有其他管理设备。换机前请先运行 python3 -I pair.py --read-only，输入原管理设备编号并确认。')
        print('设备',tag, '将获得验证及更换密钥权限' if grant else '将恢复只读')
        if not confirm('确认请键入 yes '):return
        fd,name=tempfile.mkstemp(dir=AUTH.parent,prefix='.morning-radio-')
        try:
            with os.fdopen(fd,'wb') as dest:
                os.fchmod(dest.fileno(),0o600)
                dest.write(data.replace(old.encode(),new.encode(),1))
                dest.flush()
                os.fsync(dest.fileno())
            if not os.path.samestat(before,AUTH.stat()) or AUTH.read_bytes()!=data:raise PairError('授权文件已变化，请核对后再试。')
            os.replace(name,AUTH)
        finally:Path(name).unlink(missing_ok=True)
        print('已更新该设备权限，下一次连接生效')

def cli(args):
    try:
        if not args:main()
        elif args in (['--owner'],['--read-only']):permission(args[0]=='--owner')
        else:raise PairError('用法为 python3 -I pair.py，可选 --owner 或 --read-only。')
    except PairError as e:return str(e)
    except (EOFError,KeyboardInterrupt):return '输入已中止，请重新确认当前配对状态。'
    except PermissionError:return '权限不足，请核对 ec2-user 账户、SSH 目录和授权文件权限。'
    except FileNotFoundError:return '未找到 SSH 授权文件或主机公钥，请联系管理员。'
    except OSError:return '文件操作失败，请检查磁盘空间和 SSH 目录。'
    except (ValueError,IndexError):return '配对记录格式异常，请联系管理员检查。'

if __name__=='__main__':
    sys.exit(cli(sys.argv[1:]))

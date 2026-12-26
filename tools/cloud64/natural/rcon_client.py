import socket,struct,sys,time,pathlib
BASE=pathlib.Path(__file__).resolve().parent
p={}
for line in (BASE/'server.properties').read_text().splitlines():
    if '=' in line:
        k,v=line.split('=',1);p[k]=v

def recv_exact(s,n):
    buf=b''
    while len(buf)<n:
        x=s.recv(n-len(buf))
        if not x: raise ConnectionError('RCON connection closed')
        buf+=x
    return buf
class Rcon:
    def __init__(self):
        self.s=socket.create_connection(('127.0.0.1',int(p['rcon.port'])),timeout=15)
        self.s.settimeout(15)
        self.send(123,3,p['rcon.password'])
        pid,typ,out=self.recv()
        if pid==-1: raise RuntimeError('RCON authentication rejected')
    def send(self,pid,typ,data):
        packet=struct.pack('<ii',pid,typ)+data.encode('utf-8')+b'\0\0'
        self.s.sendall(struct.pack('<i',len(packet))+packet)
    def recv(self):
        length=struct.unpack('<i',recv_exact(self.s,4))[0]
        if length<10 or length>500000:raise ValueError('Bad RCON length '+str(length))
        block=recv_exact(self.s,length)
        pid,typ=struct.unpack('<ii',block[:8])
        return pid,typ,block[8:-2].decode('utf-8','replace')
    def cmd(self,cmd):
        self.send(777,2,cmd)
        pid,typ,out=self.recv()
        if pid!=777:raise RuntimeError('Bad RCON ID: '+str(pid))
        return out
    def close(self): self.s.close()
if __name__=='__main__':
    r=Rcon()
    try:
        for a in sys.argv[1:]:
            if a.startswith('wait='):
                print('WAIT '+a[5:]+'s',flush=True);time.sleep(float(a[5:]))
            else:
                answer=r.cmd(a)
                print('> '+a+'\n'+answer,flush=True)
    finally:r.close()

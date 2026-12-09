import sys
import paramiko

HOST = "192.168.131.128"
USER = "jxy"
PASSWORD = "wlgc1234"

def upload(local, remote):
    t = paramiko.Transport((HOST, 22))
    t.connect(username=USER, password=PASSWORD)
    s = paramiko.SFTPClient.from_transport(t)
    s.put(local, remote)
    s.close()
    t.close()
    print("uploaded", local, "->", remote)

def download(remote, local):
    t = paramiko.Transport((HOST, 22))
    t.connect(username=USER, password=PASSWORD)
    s = paramiko.SFTPClient.from_transport(t)
    s.get(remote, local)
    s.close()
    t.close()
    print("downloaded", remote, "->", local)

def run(cmd, timeout=120):
    cli = paramiko.SSHClient()
    cli.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    cli.connect(HOST, username=USER, password=PASSWORD, timeout=15)
    try:
        stdin, stdout, stderr = cli.exec_command(cmd, timeout=timeout, get_pty=True)
        return stdout.read().decode("utf-8", "replace")
    finally:
        cli.close()

if __name__ == "__main__":
    mode = sys.argv[1]
    if mode == "up":
        upload(sys.argv[2], sys.argv[3])
    elif mode == "down":
        download(sys.argv[2], sys.argv[3])
    elif mode == "run":
        print(run(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 120))

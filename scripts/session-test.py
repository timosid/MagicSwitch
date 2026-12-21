from pathlib import Path
import subprocess,hashlib,threading
kernel=Path(".local/linux")
if hashlib.sha256(kernel.read_bytes()).hexdigest()!="0c57da85c644612106cba32d3528151c73b752ad72eb0f20b898f677406e5e65":
    raise ValueError("kernel")
cmd=[".local/qemu/qemu-system-aarch64.exe","-machine","virt","-cpu","cortex-a72","-accel","tcg","-m","1024","-nodefaults","-display","none","-nic","none","-monitor","none","-serial","stdio","-no-reboot","-kernel",kernel,"-initrd","out/session/ram","-append","console=ttyAMA0 rdinit=/init panic=1 quiet"]
legacy=Path(".local/linux-v1")
if hashlib.sha256(legacy.read_bytes()).hexdigest()!="84b9c190bb4589c4a9527e3191fec051f9f115e88f0a3e8afae96ba0dfb4dfef":
    raise ValueError("Bookworm kernel")
for mode in ("hybrid","pids","no-pids"):
    disabled=mode=="no-pids"
    profile=None
    passed=[]
    args=cmd[:-1]+[cmd[-1]+(" ms.legacy=1" if mode=="hybrid" else " cgroup_disable=pids" if disabled else "")]
    if mode=="hybrid":args[args.index(kernel)]=legacy
    with subprocess.Popen(args,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.STDOUT) as vm:
        timer=threading.Timer(100,vm.kill)
        timer.start()
        try:
            for line in vm.stdout:
                if line.startswith(b"PROFILE "):profile=line.strip()
                if line.startswith(b"SESSION_PASS "):passed.append(line.split()[1].decode())
                print(line.decode(errors="replace").strip(),flush=True)
                if line.strip()==b"SESSION_BENCH_FAIL":raise SystemExit("Bench failure")
                if line.strip()==b"SESSION_BENCH_PASS":break
            else:raise SystemExit("VM failed")
        finally:
            timer.cancel()
            vm.kill()
    if mode=="hybrid":
        if profile!=b"PROFILE hybrid" or passed!=["legacy_ram","legacy_stop","manager_crash","legacy_stop"]:
            raise SystemExit("Hybrid profile failed")
        continue
    expected=[] if disabled else ["stop","controller_crash","lost_control","bad_exec","early_crash","manager_crash","stop"]
    expected+=["cpu_load","ram_load","manager_root_lost","uid_limit"]
    if profile!=(b"PROFILE pids=absent" if disabled else b"PROFILE pids=available") or passed!=expected:
        raise SystemExit(f"Unexpected VM profile or cases: {profile} {passed}")

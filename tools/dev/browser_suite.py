"""Own only the processes for this isolated E2E run."""
import argparse, contextlib, os, socket, subprocess, time, urllib.request
from isolated_tests import ROOT, BACKEND, database, require

def ready(proc, url):
    for _ in range(120):
        if proc.poll() is not None:
            raise RuntimeError(f'{url} terminated, see output/test-reports')
        try:
            with urllib.request.urlopen(url,timeout=2) as response:
                if response.status==200: return
        except OSError:
            time.sleep(.5)
    raise RuntimeError(f'{url} not ready')

def stop(proc):
    if proc.poll() is None:
        proc.terminate()
        proc.wait(timeout=20)

def run(smoke, only):
    out=ROOT/'output/test-reports'
    out.mkdir(parents=True,exist_ok=True)
    for port in [18080,15173,15174]:
        with socket.socket() as s:
            s.bind(('127.0.0.1',port))
    if not (only or smoke):
        with database() as (env,_):
            subprocess.run([require('mvn'),'test'],cwd=BACKEND,env=env,check=True)
    with database() as (env,_), contextlib.ExitStack() as stack:
        def start(cmd,folder,log,config):
            f=stack.enter_context((out/log).open('wb'))
            child=subprocess.Popen(cmd,cwd=folder,env=config,stdout=f,stderr=subprocess.STDOUT)
            stack.callback(stop,child)
            return child
        subprocess.run([require('mvn'),'-q','package','-DskipTests'],cwd=BACKEND,env=env,check=True)
        jar=next((BACKEND/'target').glob('elderly-care-server-*.jar'))
        api='http://127.0.0.1:18080'
        backend=start([require('java'),'-jar',str(jar),'--server.port=18080','--server.address=127.0.0.1'],
                      BACKEND,'server.log',dict(env,APP_LOGIN_RATE_LIMIT_ENABLED='false',
                      CORS_ALLOWED_ORIGINS='http://127.0.0.1:15173,http://127.0.0.1:15174'))
        ready(backend,api+'/api/v1/health')
        browser_env=dict(os.environ,YILIN_API_TARGET=api,YILIN_ISOLATED='1')
        for app,port in [('admin-web',15173),('mobile-web',15174)]:
            folder=ROOT/'frontend'/app
            proc=start([require('node'),'node_modules/vite/bin/vite.js','--port',str(port),'--strictPort'],
                       folder,app+'.log',browser_env)
            ready(proc,f'http://127.0.0.1:{port}/')
        command=[require('node'),'node_modules/playwright/cli.js','test']
        if smoke: command+=['--project=chromium','--grep','@smoke']
        subprocess.run(command,cwd=ROOT/'tools/e2e',env=browser_env,check=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--smoke',action='store_true')
    parser.add_argument('--browser-only',action='store_true')
    args=parser.parse_args()
    run(args.smoke,args.browser_only)

"""Run the Java tests on an isolated local MySQL 8 instance (Python 3.11+)."""
import argparse, base64, contextlib, os, pathlib, secrets, shutil, socket, subprocess, tempfile, time

ROOT = pathlib.Path(__file__).resolve().parents[2]
BACKEND = ROOT / 'backend/elderly-care-server'

def require(command):
    exe = shutil.which(command)
    if not exe:
        raise RuntimeError(f'Missing {command}')
    return exe

@contextlib.contextmanager
def database():
    port = os.environ.get('YILIN_TEST_PORT','13306')
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', int(port)))
    with tempfile.TemporaryDirectory(prefix='yilin-db-') as directory:
        home = pathlib.Path(directory)
        data = home / 'data'
        secret = secrets.token_hex(24)
        env = dict(os.environ, MYSQL_PWD=secret, DB_PASSWORD=secret, DB_USERNAME='root',
                   DB_NAME='elderly_care_db', DB_PORT=port, DB_HOST='127.0.0.1',
                   SPRING_PROFILES_ACTIVE='dev', APP_UPLOAD_DIR=str(home/'uploads'),
                   JWT_SECRET=base64.b64encode(secrets.token_bytes(48)).decode(),
                   APP_SCHEDULE_ENABLED='false')
        env.update(SPRING_DATASOURCE_URL=f'jdbc:mysql://127.0.0.1:{port}/elderly_care_db?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true',
                   SPRING_DATASOURCE_USERNAME='root', SPRING_DATASOURCE_PASSWORD=secret)
        server = [require('mysqld'), '--no-defaults', f'--datadir={data}']
        subprocess.run(server+['--initialize-insecure','--console'],check=True)
        init = home / 'bootstrap.sql'
        init.write_text(f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{secret}';\n")
        args = ['--no-defaults','-h127.0.0.1','-uroot','-P'+port,'--protocol=tcp']
        client = [require('mysql'),*args,'--default-character-set=utf8mb4','-BN']
        admin = require('mysqladmin')
        proc = subprocess.Popen(server+['--bind-address=127.0.0.1','--mysqlx=OFF','--port='+port,
                                        '--console',f'--init-file={init}'])
        verified = False
        try:
            for _ in range(80):
                if proc.poll() is not None:
                    raise RuntimeError('Temporary server failed')
                result = subprocess.run(client+['-e','SELECT @@datadir'],capture_output=True,env=env)
                if result.returncode == 0:
                    if not data.samefile(result.stdout.decode().strip()):
                        raise RuntimeError('Wrong MySQL instance')
                    verified = True
                    break
                time.sleep(.25)
            if not verified:
                raise RuntimeError('MySQL startup timeout')
            def reset():
                files = [ROOT/'database/schema.sql', ROOT/'database/init-data.sql']
                files += sorted((ROOT/'database/migration').glob('V*__*.sql'),key=lambda f:int(f.name.split('_')[0][1:]))
                for f in files:
                    if f.name.startswith('V') and int(f.name.split('_')[0][1:]) < 10:
                        continue
                    with f.open('rb') as script:
                        subprocess.run(client,stdin=script,env=env,check=True)
            reset()
            yield env, reset
        finally:
            if verified and proc.poll() is None:
                subprocess.run([admin,*args,'shutdown'],env=env,check=False)
            if verified:
                for _ in range(100):
                    if proc.poll() is not None:
                        break
                    time.sleep(.2)
            if proc.poll() is None:
                proc.terminate()
            proc.wait(timeout=25)

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--tests')
    opts = parser.parse_args()
    with database() as (env, reset):
        subprocess.run([require('mvn'),'test']+(['-Dtest='+opts.tests] if opts.tests else []),
                       cwd=BACKEND,env=env,check=True)

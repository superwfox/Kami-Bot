"""打包已经通过验证的 JAR，仅复制空白模板，绝不读取开发机 config.yml。"""
from datetime import datetime, timedelta, timezone
from pathlib import Path
import hashlib
import shutil
import subprocess
import zipfile

root = Path(__file__).resolve().parents[1]
stamp = datetime.now(timezone(timedelta(hours=8))).strftime('%Y%m%d-%H%M%S')
bundle = root / 'dist' / ('Kami-Official-deploy-' + stamp)
bundle.mkdir(parents=True, exist_ok=False)
jar = root / 'target/kami-qqbot.jar'
shutil.copyfile(jar, bundle / 'kami-qqbot.jar')
shutil.copyfile(root / 'deployment/config.example.yml', bundle / 'config.yml')
(bundle / 'config.yml').chmod(0o600)
for name in ('start.command', 'start.bat', 'README.txt'):
    content = (root / 'deployment' / name).read_text()
    if name.endswith('.bat'):
        content = content.replace('\r\n', '\n').replace('\n', '\r\n')
    (bundle / name).write_bytes(content.encode('utf-8'))
(bundle / 'start.command').chmod(0o755)
base = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
(bundle / 'BUILD-INFO.txt').write_text(
    'Source base: ' + base + '\n包含当前本地代码改动（如未提交则为工作区快照）。\n'
    '验证：mvn -B clean verify（JUnit 单元测试）与 SynthIdSmoke 离线检查通过。\n'
    '未在联网环境执行：真实 OpenAI 密钥鉴权、真实图片识别与 QQ 消息收发联调。\n', encoding='utf-8')
files = sorted(bundle.iterdir())
(bundle / 'SHA256SUMS.txt').write_text(''.join(
    hashlib.sha256(p.read_bytes()).hexdigest() + '  ' + p.name + '\n' for p in files), encoding='utf-8')
archive = bundle.with_suffix('.zip')
with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED) as output:
    for file in sorted(bundle.iterdir()):
        output.write(file, bundle.name + '/' + file.name)
with zipfile.ZipFile(archive) as output:
    assert output.testzip() is None
    config = output.read(bundle.name + '/config.yml').decode()
    for key in ('appId', 'clientSecret', 'openaiApiKey'):
        assert key + ': ""' in config
with zipfile.ZipFile(jar) as output:
    assert 'config.yml' not in output.namelist()
    assert 'com/kami/qqbot/SynthIdRelated/SynthIdHandler.class' in output.namelist()
print('ZIP=' + str(archive))
print('CONFIG=' + str(bundle / 'config.yml'))
print('BYTES=' + str(archive.stat().st_size))
print('SHA256=' + hashlib.sha256(archive.read_bytes()).hexdigest())

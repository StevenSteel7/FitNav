#!/usr/bin/env python3
"""Build isolated fixtures and run real permission/capture UI on the Android 12+ AVD matrix."""
import argparse, hashlib, json, os, pathlib, re, shlex, shutil, subprocess as sp, time, zipfile
ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = pathlib.Path(__file__).resolve().parent
SDK = pathlib.Path(os.environ.get('ANDROID_HOME', str(pathlib.Path.home()/'Library/Android/sdk')))
JAVA = pathlib.Path(os.environ.get('JAVA_HOME','/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home'))
BT = SDK/'build-tools/36.0.0'
ADB = str(SDK/'platform-tools/adb')
SERIAL = 'emulator-5580'
NAMES = {31:'12',32:'12L',33:'13',34:'14',35:'15',36:'16',37:'17'}

def command(args, *, timeout=120, check=True):
    p=sp.run(list(map(str,args)),capture_output=True,text=True,timeout=timeout,
             env=dict(os.environ,JAVA_HOME=str(JAVA)))
    if check and p.returncode: raise RuntimeError(f'{args}: {p.stdout}\n{p.stderr}')
    return p.stdout+p.stderr

def adb(*args, **kw): return command([ADB,'-s',SERIAL,*args],**kw)
def shell(*args, **kw): return adb('shell',shlex.join(list(map(str,args))),**kw)

def build_apk(out, name, java, manifest, target_classes=None):
    work=out/'build'/name; classes=work/'classes'; dex=work/'dex'
    classes.mkdir(parents=True,exist_ok=True);dex.mkdir(parents=True,exist_ok=True)
    jar=SDK/'platforms/android-36/android.jar'
    cp=str(jar)+(os.pathsep+str(target_classes) if target_classes else '')
    command([JAVA/'bin/javac','-source','8','-target','8','-cp',cp,'-d',classes,java])
    apk=work/(name+'.apk')
    command([BT/'aapt2','link','-I',jar,'--manifest',manifest,'-o',apk])
    command([BT/'d8','--lib',jar,'--min-api','31','--output',dex,*classes.rglob('*.class')])
    with zipfile.ZipFile(apk,'a') as z:z.write(dex/'classes.dex','classes.dex')
    command([BT/'apksigner','sign','--ks',pathlib.Path.home()/'.android/debug.keystore',
             '--ks-pass','pass:android','--key-pass','pass:android',apk])
    return apk

def save_report(out, results, apk):
    results=sorted(results,key=lambda entry:entry['api'])
    payload={'apk':str(apk),'apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest(), 'results':results}
    (out/'results.json').write_text(json.dumps(payload,indent=2)+'\n')
    lines=['# Android compatibility checks','',f'APK SHA-256: `{payload["apk_sha256"]}`','',
           f'{sum(r["result"]=="PASS" for r in results)}/{len(results)} Android versions passed; {sum(len(r.get("checks",[])) for r in results)} check groups passed.', '',
           '| Android | API | Result | Passed stages |','|---|---:|---|---:|']
    for r in results:lines.append(f'| {r["android"]} | {r["api"]} | {r["result"]} | {len(r.get("checks",[]))} |')
    lines += ['', 'Tests exercise fresh onboarding, real system permission dialogs (including denial and retry), notification-access Settings, accessibility binding, route readiness, settings Save/Back, screen-sharing denial/approval, actual MediaProjection frames, capture notifications, optional touch lock off/on, Volume Up, restart, and dynamic color. Touch lock defaults off and declining its access must not block navigation.', '',
              'The tested APK fixes capture-stop cleanup: it removes the recording notification before releasing resources and prevents a retired Bluetooth transfer worker from overwriting a newer capture session. Each version includes a deterministic regression for this race.', '',
              'Maps notification callbacks are simulated in the test APK because the AVDs contain Google-signed Maps. Notification-access Settings and actual listener binding are tested through Android. The callback fixture is never included in the Fit Nav APK. Actual Google Maps/GPS/PiP content and physical Fit3 Bluetooth transfers are outside these emulator checks.', '']
    for r in results:
        lines += [f'## Android {r["android"]} (API {r["api"]})', '', f'Result: **{r["result"]}**', '',
                  f'Build: `{r.get("fingerprint","unavailable")}`', '', f'[Instrumentation output](api{r["api"]}/instrumentation.txt) · [Runtime errors](api{r["api"]}/runtime-errors.txt)', '',
                  f'[First launch](api{r["api"]}/screenshots/first-launch.png) · [Navigation ready](api{r["api"]}/screenshots/navigation-ready.png) · [Settings](api{r["api"]}/screenshots/settings.png)', '']
        lines += ['- '+x for x in r.get('checks',[])]
        if r.get('error'):lines += ['', 'Failure: '+r['error']]
        lines += ['']
    (out/'report.md').write_text('\n'.join(lines))

def wait_boot():
    deadline=time.monotonic()+240
    while time.monotonic()<deadline:
        try:
            if shell('getprop','sys.boot_completed',timeout=10).strip()=='1':return
        except (RuntimeError,sp.TimeoutExpired):pass
        time.sleep(1)
    raise TimeoutError('Emulator did not finish booting')

def main():
    global SERIAL
    p=argparse.ArgumentParser()
    p.add_argument('--apis',default='31,32,33,34,35,36,37')
    p.add_argument('--output',type=pathlib.Path,default=ROOT/'local/validation/android-compat-2026-12-05')
    p.add_argument('--reuse-first',action='store_true')
    p.add_argument('--port',type=int,default=5580)
    p.add_argument('--gpu',default='host',choices=('swiftshader','host','auto'))
    p.add_argument('--keep-on-failure',action='store_true')
    p.add_argument('--continue',dest='resume',action='store_true')
    a=p.parse_args();SERIAL=f'emulator-{a.port}'
    out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
    apk=ROOT/'app/build/outputs/apk/debug/app-debug.apk'
    target_classes=ROOT/'app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes'
    test=build_apk(out,'test',SOURCE/'CompatChecks.java',SOURCE/'test-manifest.xml',target_classes)
    results=json.loads((out/'results.json').read_text())['results'] if a.resume and (out/'results.json').exists() else []
    selected=set(map(int,a.apis.split(',')))
    apk_hash=hashlib.sha256(apk.read_bytes()).hexdigest()
    if any(r['api'] not in selected and r.get('apk_sha256')!=apk_hash for r in results):
        raise RuntimeError('Retained results use a different APK. Rerun the complete matrix or choose a new output folder.')
    archived_apk=out/'FitNav-debug.apk'
    shutil.copy2(apk,archived_apk)
    apk=archived_apk
    for number,api in enumerate(map(int,a.apis.split(','))):
        entry={'api':api,'android':NAMES[api],'result':'FAIL','checks':[],'gpu':a.gpu,
               'apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest()}
        dest=out/f'api{api}';dest.mkdir(exist_ok=True)
        # Keep reruns from mixing old failure screenshots/logs into the latest result.
        if (dest/'screenshots').exists():shutil.rmtree(dest/'screenshots')
        for old in ('anr-details.txt','logcat.txt'):(dest/old).unlink(missing_ok=True)
        process=None;emulator_log=None
        print(f'=== Android {NAMES[api]} / API {api}: booting ===',flush=True)
        try:
            if not(a.reuse_first and number==0):
                name=f'FitNav_Compat_API{api}'
                emulator_log=(dest/'emulator.log').open('w')
                process=sp.Popen([str(SDK/'emulator/emulator'),'-avd',name,'-port',str(a.port),'-read-only','-no-window','-no-audio','-no-snapshot','-no-boot-anim','-gpu',a.gpu],stdout=emulator_log,stderr=sp.STDOUT)
            wait_boot();entry['fingerprint']=shell('getprop','ro.build.fingerprint').strip()
            actual=int(shell('getprop','ro.build.version.sdk').strip());assert actual==api,(actual,api)
            shell('svc','power','stayon','true')
            shell('settings','put','global','always_finish_activities','0')
            for setting in ('window_animation_scale','transition_animation_scale','animator_duration_scale'):
                shell('settings','put','global',setting,'0')
            shell('settings','put','system','screen_off_timeout','1800000');shell('input','keyevent','82');shell('wm','dismiss-keyguard')
            time.sleep(8) # Let first-boot System UI and wallpaper overlays finish before permission dialogs.
            shell('am','start','-W','-a','android.settings.SETTINGS')
            shell('input','keyevent','3');time.sleep(3)
            adb('uninstall','dev.fitnav.bridge',check=False)
            adb('install','--no-incremental',apk);adb('install','--no-incremental',test)
            adb('logcat','-c')
            print(f'=== Android {NAMES[api]}: running permission/capture UI ===',flush=True)
            with (dest/'instrumentation.txt').open('w') as log:
                run=sp.Popen([ADB,'-s',SERIAL,'shell','am','instrument','-w','-r','dev.fitnav.compat/dev.fitnav.bridge.CompatChecks'],stdout=sp.PIPE,stderr=sp.STDOUT,text=True)
                start=time.monotonic()
                for line in run.stdout:
                    log.write(line);log.flush()
                    if 'PASS:' in line or 'stream=' in line or 'compat_success=' in line:print(f'API {api}: {line.strip()}',flush=True)
                    if time.monotonic()-start>600:run.kill();raise TimeoutError('Compatibility instrumentation exceeded 10 minutes')
                run.wait(timeout=10)
            text=(dest/'instrumentation.txt').read_text()
            entry['checks']=re.findall(r'^INSTRUMENTATION_STATUS: stream=PASS: (.+)$',text,re.M)
            entry['result']='PASS' if 'INSTRUMENTATION_RESULT: compat_success=true' in text else 'FAIL'
            if entry['result']=='FAIL':entry['error']=text[-6000:]
        except Exception as error:
            entry['error']=str(error);print(f'API {api}: ERROR: {error}',flush=True)
            (dest/'instrumentation.txt').touch(exist_ok=True)
        finally:
            try:(dest/'runtime-errors.txt').write_text(adb('logcat','-d','-s','AndroidRuntime:E',timeout=20,check=False))
            except Exception as e:(dest/'runtime-errors.txt').write_text(str(e))
            if entry['result']=='FAIL':
                try:(dest/'anr-details.txt').write_text(shell('dumpsys','dropbox','--print','data_app_anr',timeout=30,check=False))
                except Exception as e:(dest/'anr-details.txt').write_text(str(e))
                try:(dest/'logcat.txt').write_text(adb('logcat','-d','-b','all',timeout=25,check=False))
                except Exception:pass
            try:adb('pull','/sdcard/Android/data/dev.fitnav.bridge/files/compat',dest/'screenshots',timeout=40,check=False)
            except Exception:pass
            results=[x for x in results if x['api']!=api]+[entry];save_report(out,results,apk)
            print(f'=== Android {NAMES[api]}: {entry["result"]}; {len(entry["checks"])} stages ===',flush=True)
            keep=a.keep_on_failure and entry['result']=='FAIL'
            if not keep:
                try:adb('emu','kill',timeout=15,check=False)
                except Exception:pass
                if process:
                    try:process.wait(timeout=20)
                    except sp.TimeoutExpired:process.terminate()
            if emulator_log:emulator_log.close()
            time.sleep(2)
        if keep:
            print('Emulator kept for failure inspection.',flush=True)
            break
    print('Report:',out/'report.md',flush=True)
    return 0 if all(x['result']=='PASS' for x in results) else 1

if __name__=='__main__':raise SystemExit(main())

"""Render the real Android logo metadata in an isolated Android 12 emulator."""
import hashlib, importlib.util, json, pathlib, shutil, subprocess, time
ROOT=pathlib.Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('compat',ROOT/'tools/android-compat/run.py')
compat=importlib.util.module_from_spec(spec);spec.loader.exec_module(compat)
out=ROOT/'local/validation/app-icon-metadata-2026-12-05';out.mkdir(parents=True,exist_ok=True)
apk=ROOT/'app/build/outputs/apk/debug/app-debug.apk'
test=compat.build_apk(out,'icon-test',ROOT/'tools/android-compat/IconMetadataChecks.java',
        ROOT/'tools/android-compat/icon-metadata-manifest.xml',
        ROOT/'app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes')
with (out/'emulator.log').open('w') as log:
    process=subprocess.Popen([str(compat.SDK/'emulator/emulator'),'-avd','FitNav_Compat_API31','-port','5580',
            '-read-only','-no-window','-no-audio','-no-snapshot','-no-boot-anim','-gpu','host'],stdout=log,stderr=subprocess.STDOUT)
    try:
        print('Booting isolated Android 12 metadata check...',flush=True)
        compat.wait_boot()
        compat.adb('uninstall','dev.fitnav.bridge',check=False)
        compat.adb('install','--no-incremental','-r',apk)
        compat.adb('install','--no-incremental','-r',test)
        result=compat.shell('am','instrument','-w','-r','dev.fitnav.iconcheck/dev.fitnav.bridge.IconMetadataChecks',timeout=90)
        (out/'instrumentation.txt').write_text(result)
        assert 'success=true' in result,result
        compat.adb('pull','/sdcard/Android/data/dev.fitnav.bridge/files/fitnav.meta',out/'fitnav.meta')
        shutil.copy2(apk,out/'FitNav-debug.apk')
        (out/'report.json').write_text(json.dumps({'android_api':31,'apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),
                'result':'PASS','checks':['Android VectorDrawable rendered actual icon metadata','Colors and 32px glyph valid',
                'Repair upgrades legacy metadata','Metadata exported for ARM loader tests',
                'Automatic route and route-end sending ignore old disabled preference',
                'Missing Bluetooth permission prevents Bluetooth transfer']},indent=2)+'\n')
        print(result,flush=True)
    finally:
        compat.adb('emu','kill',check=False,timeout=15)
        try:process.wait(timeout=20)
        except subprocess.TimeoutExpired:process.terminate()

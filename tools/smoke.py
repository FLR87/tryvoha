import subprocess, time, re, html, datetime
P = 'ua.flr.tryvoha'
import os; os.makedirs('o', exist_ok=True)
rep = open('o/report.txt', 'w')
def say(*a):
    print(*a, flush=True); print(*a, file=rep, flush=True)
def sh(c, t=60):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, timeout=t).stdout
    except Exception as e: return 'ERR %s' % e
def adb(*a): return subprocess.run(['adb', *a], capture_output=True, text=True).stdout
def shot(n):
    with open('o/%s.png' % n, 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def prefs(): return sh('cat /data/data/%s/shared_prefs/tryvoha.xml' % P)
def cpu():
    s = 0
    for l in sh('ps -A -o PID,NAME').splitlines():
        f = l.split(None, 1)
        if len(f) == 2 and ('tryvoha' in f[1] or 'sandboxed_process' in f[1]):
            x = sh('cat /proc/%s/stat' % f[0])
            if ')' in x: y = x.rsplit(')', 1)[1].split(); s += int(y[11]) + int(y[12])
    return s / 100
def held(): return bool(re.search(r"PARTIAL_WAKE_LOCK\s+'tryvoha", sh('dumpsys power')))
def notif():
    d = sh('dumpsys notification --noredact'); out = []
    for b in d.split('NotificationRecord(')[1:]:
        if 'pkg=' + P not in b[:300]: continue
        g = lambda k: (re.search(r'android\.%s=String \((.*)\)' % k, b) or [0, ''])[1]
        i = re.search(r'\bid=(\d+)', b)
        x = (i and i[1], g('title'), g('text'))
        if x not in out: out.append(x)
    return out
def setup(apk, online=True):
    adb('uninstall', P); say('install', apk, adb('install', apk).strip())
    sh('pm grant %s android.permission.POST_NOTIFICATIONS; dumpsys deviceidle whitelist +%s; dumpsys battery unplug' % (P, P))
    for x in ('wifi', 'data'): sh('svc %s %s' % (x, 'enable' if online else 'disable'))
    time.sleep(8 if online else 4)
    u = re.search(r'userId=(\d+)', sh('dumpsys package ' + P))[1]
    d = '/data/data/%s/shared_prefs' % P
    sh("mkdir -p %s; echo '<map><boolean name=\"enabled\" value=\"true\" /></map>' > %s/tryvoha.xml; chown -R %s:%s %s; chmod 771 %s; chmod 660 %s/tryvoha.xml; restorecon -R %s" % (d, d, u, u, d, d, d, d))
    sh('logcat -c'); sh('am start -W -n %s/.MainActivity' % P); time.sleep(30)
    return u
def net(u):
    r = sh('iptables -vxnL OUTPUT'); s = [int(l.split()[0]) for l in r.splitlines() if 'owner UID match ' + u in l]
    return s if len(s) == 2 else [0, 0]
def tap(text, tries=1):
    for _ in range(tries):
        sh('uiautomator dump /sdcard/u.xml'); x = html.unescape(sh('cat /sdcard/u.xml'))
        m = re.search(r'<node[^>]*text="[^"]*%s[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % text, x)
        if m:
            a = list(map(int, m.groups()))
            if a[3] - a[1] > 20 and a[3] < 2300: sh('input tap %d %d' % ((a[0] + a[2]) / 2, (a[1] + a[3]) / 2)); return True
        sh('input swipe 500 1700 500 800 400'); time.sleep(1.5)
    return False

adb('root'); time.sleep(5); sh('settings put global auto_time_zone 0; cmd alarm set-timezone Europe/Kiev')
def compare(name, apk):
    u = setup(apk); shot(name)
    for r in ('--syn', ''): sh('iptables -I OUTPUT -p tcp %s -m owner --uid-owner %s -j ACCEPT' % (r, u))
    sh('input keyevent HOME'); time.sleep(5); sh('iptables -Z OUTPUT')
    c, t, w = cpu(), time.time(), []
    while time.time() - t < 180: w.append(held()); time.sleep(3)
    t = time.time() - t; k = net(u)
    say('%s, згорнуто %d с: процесор %.1f с, пакетів %s, не спав %d%% проб' % (name, t, cpu() - c, k, 100 * sum(w) / len(w)))
    say(notif()); say(re.findall(r'name="(?:offOn|offRed|napBan|napLate)"[^/]*', prefs()))
    say(sh("logcat -d | grep -E 'FATAL|AndroidRuntime|tryvoha *:|Throttl' | grep -v '\tat ' | tail -15"))
compare('v19', 'o19.apk'); compare('v110', 'app/out/tryvoha.apk')

say('--- сон без мережі, Doze')
setup('app/out/tryvoha.apk', False)
sh('input keyevent HOME; input keyevent 223'); time.sleep(2); say(sh('dumpsys deviceidle force-idle').strip())
sh('logcat -c'); t = time.time(); w = []
while time.time() - t < 260: w.append(held()); time.sleep(2)
say('не спав %d%% проб; стан %s' % (100 * sum(w) / len(w), sh('dumpsys deviceidle get deep').strip()))
say(sh("logcat -d -v time | grep 'джерело 3'")); say(sh('dumpsys alarm | grep -A3 "tryvoha.*Tick" | head -8'))
say(re.findall(r'name="(?:napBan|napLate)"[^/]*', prefs()), notif())
sh('dumpsys deviceidle unforce; input keyevent 224; wm dismiss-keyguard')

say('--- кнопки')
u = setup('app/out/tryvoha.apk'); shot('app')
sh('cmd statusbar expand-notifications'); time.sleep(3); shot('shade1')
say('натиснув «Замутити» у шторці:', tap('Замутити')); time.sleep(3)
say(re.findall(r'name="mute"[^/]*', prefs()), notif()); shot('shade2')
say('натиснув «Увімкнути звук»:', tap('Увімкнути звук')); time.sleep(3); say(re.findall(r'name="mute"[^/]*', prefs()))
sh('cmd statusbar collapse'); time.sleep(2)
say('натиснув «На 1 годину»:', tap('На 1 годину', 14)); time.sleep(4); say(re.findall(r'name="hush"[^/]*', prefs()), notif()); shot('hush')
sh('cmd statusbar expand-notifications'); time.sleep(3); shot('shade3'); sh('cmd statusbar collapse')
c = cpu(); time.sleep(20); say('екран відкритий, процесор за 20 с: %.1f' % (cpu() - c))
sh('am start -n %s/.MainActivity' % P); sh('input keyevent HOME'); time.sleep(3); sh('am start -n %s/.MainActivity' % P); time.sleep(4)
say(sh("logcat -d | grep -E 'FATAL|AndroidRuntime|tryvoha *:|chromium.*(ERROR|CONSOLE)' | grep -v '\tat ' | tail -30"))

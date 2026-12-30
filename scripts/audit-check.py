import subprocess,time,re,threading,functools,http.server,os
import xml.etree.ElementTree as ET
P="app.vela.launcher"; O=os.path.abspath("out"); T0=time.time()
def adb(*a):
    try: r=subprocess.run(["adb",*a],capture_output=True,text=True,timeout=120); return r.stdout+r.stderr
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb("shell",c)
def pic(n): adb("emu","screenrecord","screenshot",f"{O}/audit-{n}.png")
def nodes():
    sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
    try: return [dict(e.attrib,b=[int(x) for x in re.findall(r"-?\d+",e.get("bounds"))]) for e in ET.fromstring(adb("exec-out","cat","/sdcard/u.xml")).iter("node")]
    except Exception as e: print("dump failed",e); return []
def find(rx,ns=None): return next((n for n in (ns or nodes()) if re.search(rx,n["text"],re.I) or re.search(rx,n["content-desc"],re.I)),None)
def mid(n): b=n["b"]; return (b[0]+b[2])//2,(b[1]+b[3])//2
def tap(n,w=2): x,y=mid(n); sh(f"input tap {x} {y}"); time.sleep(w)
def home(w=2): sh("input keyevent KEYCODE_HOME"); time.sleep(w); sh("input keyevent KEYCODE_HOME"); time.sleep(w)
def top(): return sh("dumpsys activity activities | grep -m1 topResumedActivity").strip()
def step(f):
    print("########",f.__name__,flush=True)
    try: f()
    except Exception as e: print("  !!",repr(e))
hits=[]
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self,f,*a): hits.append(f%a)

sel=lambda ns: [ (n["text"] or n["content-desc"],n["b"]) for n in ns ]
def feed_open(): home(); sh("input swipe 200 1000 1000 1000 300"); time.sleep(5)
def drawer(): home(); sh("input swipe 540 1700 540 400 250"); time.sleep(3)
def long(n,w=2): x,y=mid(n); sh(f"input swipe {x} {y} {x} {y} 1200"); time.sleep(w)
def observers(): return sh("dumpsys content | grep -i 'com.android.calendar' | grep -v -i sync | head -8")
def pid(): return sh(f"pidof {P}").strip()
def calendar():
    sh(f"pm revoke {P} android.permission.READ_CALENDAR"); time.sleep(3); home(4); feed_open()
    ns=nodes(); print("  without access:",[n["text"] for n in ns if n["text"]][:9]); a=pid(); uid=sh(f"dumpsys package {P} | grep -m1 -oE 'appId=[0-9]+|userId=[0-9]+'").strip()
    pic("cal-0"); home(); sh(f"pm grant {P} android.permission.READ_CALENDAR"); time.sleep(2); print("  pid",a,pid(),uid); feed_open()
    print("  watching:",sh("dumpsys content | grep -A3 -i calendar | grep -i pid").strip()[:600])
    s="caller_is_syncadapter=true&account_name=t&account_type=LOCAL"
    print(sh(f"content insert --uri 'content://com.android.calendar/calendars?{s}' --bind account_name:s:t --bind account_type:s:LOCAL --bind name:s:t --bind calendar_displayName:s:Test --bind calendar_access_level:i:700 --bind ownerAccount:s:t --bind visible:i:1 --bind sync_events:i:1")[:300])
    cid=re.findall(r"_id=(\d+)",sh("content query --uri content://com.android.calendar/calendars --projection _id")); print("  calendars",cid)
    t=int(time.time()*1000)+7200000
    print(sh(f"content insert --uri content://com.android.calendar/events --bind calendar_id:i:{cid[-1]} --bind title:s:Dentist --bind dtstart:l:{t} --bind dtend:l:{t+3600000} --bind eventTimezone:s:UTC")[:300])
    time.sleep(6); print("  shown while the feed stays open:",bool(find("dentist"))); pic("cal-1")
def errors():
    global srv
    srv.shutdown(); srv.server_close(); feed_open(); sh("input swipe 540 700 540 1700 400"); time.sleep(12)
    n=None
    for _ in range(6):
        ns=nodes(); n=find("field notes: ",ns)
        if n: break
        sh("input swipe 540 1800 540 700 300"); time.sleep(1.5)
    print("  error line:",n and n["text"]); pic("errors")
def tabs():
    drawer(); 
    for i,name in enumerate(["Banking","Games","Travel","Reading","Photos","Music","Cooking"]):
        n=None
        for _ in range(5):
            n=find("^new tab$")
            if n: break
            t=find("^all apps$|^tools$|^banking$|^games$|^travel$|^reading$|^photos$|^music$"); y=mid(t)[1]; sh(f"input swipe 950 {y} 150 {y} 300"); time.sleep(1.5)
        tap(n); sh(f"input text {name}"); time.sleep(1); tap(find("^create$"),2)
    names="^(all apps|tools|banking|games|travel|reading|photos|music|cooking)$"
    row=lambda: [(n["text"],n["b"][0],n["b"][2]) for n in nodes() if re.match(names,n["text"],re.I)]
    print("  after making them:",row()); pic("tabs-0")
    for i in range(9):
        sh("input swipe 200 1300 900 1300 200"); time.sleep(1.2)
    print("  swiped to the first:",row()); pic("tabs-1")
    for i in range(8):
        sh("input swipe 900 1300 200 1300 200"); time.sleep(1.5)
        print("  step",i+1,row())
    pic("tabs-2")
def dialog():
    try:
        sh("wm size 1080x1400"); time.sleep(6); home(); sh("input swipe 540 1000 540 200 250"); time.sleep(4)
        for i in range(9): sh("input swipe 200 900 900 900 200"); time.sleep(1)
        long(find("^clock$|^messaging$|^phone$|^gallery$")); print("  menu",[n["text"] for n in nodes() if n["text"]][:14])
        tap(find("your tabs|^tabs$|drawer tabs"),2); f=lambda:[n["text"] for n in nodes() if re.match("^(tools|banking|games|travel|reading|photos|music|cooking|done)$",n["text"],re.I)]
        print("  first",f()); pic("dialog-0"); sh("input swipe 540 850 540 450 300"); time.sleep(2); print("  scrolled",f()); pic("dialog-1")
    finally: sh("wm size reset"); time.sleep(6); home()
def items(): home(); return sorted((n["content-desc"] or n["text"]) for n in nodes() if (n["content-desc"] or n["text"]) and n["b"][3]>200 and "system" not in n["package"])
def layout(): return sh(f"run-as {P} cat files/datastore/vela.preferences_pb | strings | grep -oE '[a-z0-9.]+/[A-Za-z0-9.]+@[0-9]+' | sort | uniq -c").split("\n")
def work_add(tag):
    print(sh("pm create-user --profileOf 0 --managed Work").strip()); u=re.findall(r"UserInfo\{(\d+):Work",sh("pm list users"))[-1]; print("  user",u,sh(f"am start-user -w {u}").strip()); time.sleep(10)
    for app,x,y in (("Phone",540,900),("Gallery",760,900)):
        drawer(); ns=nodes(); same=[n for n in ns if n["text"]==app]; b=[n for n in ns if n["content-desc"]=="Work app"]
        t=min(same,key=lambda n:min(abs(mid(n)[0]-mid(m)[0])+abs(mid(n)[1]-mid(m)[1]) for m in b)); pic("work-drawer-"+tag)
        X,Y=mid(t); print("  dragging",app,t["b"],"of",[n["b"] for n in same]); sh(f"input draganddrop {X} {t['b'][1]-60} {x} {y} 1500"); time.sleep(4); home()
    print("  saved for work",layout()); return u
def work():
    before=items(); print("  before",before); u=work_add("a"); print("  with work apps",items()); pic("work-1")
    print(sh(f"pm remove-user {u}").strip()); time.sleep(10); print("  after removal",items(),"same as before:",items()==before); print("  saved for work",layout()); pic("work-2")
def work_away():
    before=items(); u=work_add("b"); print("  with work apps",items()); sh("cmd package disable-user nothing"); L=sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME").strip()
    sh(f"cmd role remove-role-holder --user 0 android.app.role.HOME {P}"); sh("am start -a android.settings.SETTINGS"); time.sleep(3); sh(f"am force-stop {P}"); time.sleep(2); print("  running",repr(pid()))
    print(sh(f"pm remove-user {u}").strip()); time.sleep(6); print("  running",repr(pid()),"saved",layout()); sh(f"cmd role add-role-holder --user 0 android.app.role.HOME {P} 0"); time.sleep(3); home(6); print("  after",items(),"same as before:",items()==before); print("  saved for work",layout()); pic("work-3")
def work_paused():
    u=work_add("c"); sh(f"am stop-user -w {u}"); sh(f"run-as {P} kill -9 {pid()}"); time.sleep(3); home(6); print("  while the profile is stopped",layout()); print("  Vela alive",repr(pid())); pic("work-4")
def ids(): return sh("dumpsys appwidget | sed -n '/^Widgets/,/^Hosts/p' | grep -E 'id=|provider=' | tr -s ' ' | head -20")
def abandoned():
    print("  at first\n"+ids()); home(); sh("input swipe 540 1700 540 1700 1000"); time.sleep(2); tap(find("^add a widget$"),5); w=None
    for _ in range(6):
        w=[x for x in nodes() if re.search("photo gallery",x["text"]+x["content-desc"],re.I)]
        if w and w[-1]["b"][3]<2300: break
        sh("input swipe 540 1700 540 1000 400"); time.sleep(1.5)
    tap(w[-1],5); print("  setup open",top()); print("  left over\n"+ids())
    sh(f"run-as {P} kill -9 {pid()}"); time.sleep(1); print(sh(f"run-as {P} rm shared_prefs/pending_widget.xml; run-as {P} ls shared_prefs")); sh(f"run-as {P} kill -9 $(pidof {P})"); sh("am force-stop com.android.gallery3d"); time.sleep(1); home(); time.sleep(20); print("  20 s after the next start\n"+ids()); print("  home",items()); pic("abandoned")
def edits():
    for apk in ("before","vela"):
        print(" ",apk,adb("install","-r","-g",f"{os.environ['RUNNER_TEMP']}/{apk}.apk").strip()); time.sleep(5); home(4)
        sh(f"am start -n {P}/.SetDefaultHomeActivity"); time.sleep(3); n=None
        for _ in range(5):
            n=find("^app names")
            if n and n["b"][3]<2300: break
            sh("input swipe 540 1700 540 1000 400"); time.sleep(1.5)
        x,y=mid(n); st=lambda:[m["checked"] for m in nodes() if m["checkable"]=="true"]
        print("  start",st())
        for i in range(4): sh(f"input tap {x} {y}"); time.sleep(1.5); print("   slow tap",st())
        for i in range(4):
            t=time.time(); sh("; ".join([f"input tap {x} {y}"]*5)); d=time.time()-t; time.sleep(2); print("   5 taps in %.1f s"%d,st())
        home()
def listen():
    feed_open(); n=None
    for _ in range(6):
        n=find("tide pools")
        if n and n["b"][3]<2300: break
        sh("input swipe 540 1700 540 1000 400"); time.sleep(1.5)
    tap(n,6); b=find("listen"); print("  button",b and (b["content-desc"] or b["text"])); tap(b,2); print(sh("dumpsys audio | grep -iE 'focus' | grep -i vela | tail -6")); pic("listen"); print("  engines",sh("pm query-services --brief -a android.intent.action.TTS_SERVICE | tail -3")); time.sleep(6); print("  later",sh("dumpsys audio | sed -n '/Audio Focus stack/,/^$/p' | head -8")); home()
def midnight():
    print("  root",adb("root").strip()); time.sleep(4); adb("wait-for-device"); sh("settings put global auto_time 0"); home(3)
    print(sh("date"),sh("cmd alarm set-timezone America/New_York")); d=sh("date +%m%d").strip(); y=sh("date +%Y").strip()
    print(sh(f"date {d}2358{y}.45")); time.sleep(2); feed_open(); H=lambda:[n["text"] for n in nodes() if re.search("today|yesterday|tomorrow|day,",n["text"],re.I)]
    sh("input swipe 540 1700 540 1300 300"); time.sleep(1); print(sh("date").strip(),"headings",H()); pic("mid-0"); time.sleep(75); print(sh("date").strip(),"headings",H()); pic("mid-1")
srv=http.server.ThreadingHTTPServer(("",8000),functools.partial(H,directory=O+"/feed")); threading.Thread(target=srv.serve_forever,daemon=True).start()
for f in (work,work_away,work_paused): step(f)
print("######## crashes"); print("\n".join(adb("logcat","-d","-b","crash").splitlines()[-60:]))

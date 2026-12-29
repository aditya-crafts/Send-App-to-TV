# Local emulator only; accesses no real Firebase project. Start a fresh emulator at 127.0.0.1:8788 with demo-satv-feedback and firestore.rules.
import json, base64, time, urllib.request, urllib.error, uuid
PROJECT='demo-satv-feedback'
base=f'projects/{PROJECT}/databases/(default)/documents'
root=f'http://127.0.0.1:8788/v1/{base}'
def part(d): return base64.urlsafe_b64encode(json.dumps(d,separators=(',',':')).encode()).decode().rstrip('=')
def token(uid):
    return part({'alg':'none','typ':'JWT'})+'.'+part({'aud':PROJECT,'iss':'https://securetoken.google.com/'+PROJECT,'sub':uid,'user_id':uid,'iat':int(time.time()),'exp':int(time.time())+3600,'auth_time':int(time.time()),'firebase':{'sign_in_provider':'anonymous','identities':{}}})+'.'
def req(path, data=None, uid=None):
    hdr={'Content-Type':'application/json'}
    if uid: hdr['Authorization']='Bearer '+token(uid)
    r=urllib.request.Request(root+path,data=json.dumps(data).encode() if data is not None else None,headers=hdr)
    try:
        with urllib.request.urlopen(r,timeout=8) as x:return x.status,json.load(x)
    except urllib.error.HTTPError as e: return e.code,json.loads(e.read())
def body(uid,collection='bug_reports',logs=False,limit=True,desc='Test only',other=False):
    id=str(uuid.uuid4())
    def fields(**kw): return {k:{'stringValue':v} for k,v in kw.items()}
    f=fields(uid=uid,description=desc,appVersion='3.1.1-preview',androidVersion='16')
    if logs:f.update(fields(logs='test log'))
    if other:f.update(fields(extra='forbidden'))
    writes=[{'update':{'name':f'{base}/{collection}/{id}','fields':f},'currentDocument':{'exists':False},'updateTransforms':[{'fieldPath':'createdAt','setToServerValue':'REQUEST_TIME'}]}]
    if limit:writes += [{'update':{'name':f'{base}/feedback_limits/{uid}','fields':fields(reportId=id,collection=collection)},'updateTransforms':[{'fieldPath':'lastSubmission','setToServerValue':'REQUEST_TIME'}]}]
    return {'writes':writes},id

def check(label, expected, *args):
    code, result=req(*args)
    print(label,code,'PASS' if code==expected else 'FAIL')
    if code!=expected:
        print(json.dumps(result)[:1800]);raise AssertionError(label)
    return result
b,id=body('anon-a',logs=True)
check('authorized bug with logs',200,':commit',b,'anon-a')
check('read own report forbidden',403,'/bug_reports/'+id,None,'anon-a')
b,_=body('anon-a','feature_requests')
check('second submission within cooldown rejected',403,':commit',b,'anon-a')
time.sleep(11)
b,_=body('anon-a','feature_requests')
check('submission after cooldown accepted',200,':commit',b,'anon-a')
b,_=body('anon-b','feature_requests')
check('feature accepted',200,':commit',b,'anon-b')
b,_=body('anon-c','feature_requests',logs=True)
check('feature with logs rejected',403,':commit',b,'anon-c')
b,_=body('anon-d',limit=False)
check('missing throttle rejected',403,':commit',b,'anon-d')
b,_=body('anon-e',other=True)
check('unexpected field rejected',403,':commit',b,'anon-e')
b,_=body('anon-f',desc='x'*4001)
check('oversized description rejected',403,':commit',b,'anon-f')
b,_=body('anon-g')
check('unauthenticated rejected',403,':commit',b,None)
b,_=body('anon-h')
check('spoofed uid rejected',403,':commit',b,'anon-i')

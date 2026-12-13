"""Gate public debug APK publication on the same commit's SQL permission tests."""
import json
import os
import time
import urllib.request

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

sha=os.environ['GITHUB_SHA']
assert os.environ['GITHUB_REPOSITORY']=='idkwhatimdoinghelp25/RallyRun'
opener=urllib.request.build_opener(NoRedirect)
url='https://api.github.com/repos/idkwhatimdoinghelp25/RallyRun/actions/workflows/ring-permissions.yml/runs?per_page=30&head_sha='+sha
for attempt in range(36):
    req=urllib.request.Request(url,headers={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'Accept':'application/vnd.github+json','User-Agent':'RallyRun-CI-Gate'})
    with opener.open(req,timeout=25) as response:
        runs=json.load(response)['workflow_runs']
    matches=[r for r in runs if r['head_sha']==sha and r['head_branch']=='aria/map-first']
    if matches:
        run=max(matches,key=lambda r:r['id'])
        if run['status']=='completed':
            assert run['conclusion']=='success','SQL permissions did not pass; debug update publication blocked.'
            print('::notice title=My Ring permissions::Same-commit SQL permission tests passed.')
            break
    time.sleep(10)
else:
    raise RuntimeError('Timed out waiting for SQL permission checks; no public debug update will be published.')
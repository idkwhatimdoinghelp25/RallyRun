"""Static walking safety/lifecycle contracts; NOT an on-device continuity test."""
from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[2]
android='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
permissions={n.get(android+'name') for n in manifest.findall('uses-permission')}
assert {'android.permission.ACCESS_FINE_LOCATION','android.permission.FOREGROUND_SERVICE',
        'android.permission.FOREGROUND_SERVICE_LOCATION','android.permission.ACTIVITY_RECOGNITION',
        'android.permission.POST_NOTIFICATIONS','android.permission.WAKE_LOCK'}<=permissions
assert 'android.permission.ACCESS_BACKGROUND_LOCATION' not in permissions
service=next(n for n in manifest.findall('application/service') if n.get(android+'name')=='.WalkingService')
assert service.get(android+'exported')=='false'
assert service.get(android+'foregroundServiceType')=='location'
assert service.get(android+'stopWithTask')=='false'
feature=next(n for n in manifest.findall('uses-feature') if n.get(android+'name')=='android.hardware.sensor.stepcounter')
assert feature.get(android+'required')=='false'
source=root/'app/src/main/java/com/krabz/rallyrun'
walking=(source/'WalkingService.kt').read_text()
main=(source/'MainActivity.kt').read_text()
on_stop=main.split('override fun onStop()',1)[1].split('override fun onSaveInstanceState',1)[0]
assert 'WalkingService' not in on_stop and 'WalkingStore' not in on_stop
for contract in ('FOREGROUND_SERVICE_TYPE_LOCATION','setOngoing(true)','End & keep summary',
                 'PARTIAL_WAKE_LOCK','Sensor.TYPE_STEP_COUNTER','ACTIVITY_RECOGNITION',
                 'removeUpdates(this)','sensors.unregisterListener(this)','it.release()',
                 'START_STICKY','TripStore(this).finishWalk(summary)'):
    assert contract in walking,contract
assert 'ACCESS_BACKGROUND_LOCATION' not in walking
assert 'http' not in walking.lower() and 'ringclient' not in walking.lower()
assert walking.index('TripStore(this).finishWalk(summary)')<walking.index('finishing=true\n            store.write(null)')
assert 'Get steppin’' in main and 'requestCode==41' in main
print('::notice title=Walking contracts::Static foreground-service, permissions, cleanup, no-upload and separate-lifecycle checks passed. Real-device background tests still required.')
"""Synthetic, non-personal tagged clips for the real Android extractor/muxer tests."""
import json
import struct
from pathlib import Path
import subprocess

root=Path('app/src/androidTest/assets');root.mkdir(parents=True,exist_ok=True)
tags=['-metadata','title=PRIVATE_PHONE_TITLE','-metadata','make=PRIVATE_PHONE_MAKER',
      '-metadata','model=PRIVATE_PHONE_MODEL','-metadata','comment=PRIVATE_RECORDING_COMMENT',
      '-metadata','creation_time=2020-02-03T04:05:06Z','-metadata','location=+12.3456+078.9012/']
common=['-t','1','-c:v','libx264','-preset','ultrafast','-pix_fmt','yuv420p','-c:a','aac','-avoid_negative_ts','make_zero',
        '-movflags','use_metadata_tags']+tags
def run(args):subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y']+args,check=True)
run(['-f','lavfi','-i','color=c=blue:s=160x120:r=5','-f','lavfi','-i','sine=frequency=440:sample_rate=44100']+common+[str(root/'tagged.mp4')])
run(['-i',str(root/'tagged.mp4'),'-map','0','-c','copy','-metadata:s:v:0','rotate=90','-movflags','use_metadata_tags']+tags+[str(root/'rotated.mp4')])
# FFmpeg versions differ in rotate-tag/display-matrix conventions. Set an exact
# ISO-BMFF clockwise 90-degree matrix, independent of the host FFmpeg version.
rotated=bytearray((root/'rotated.mp4').read_bytes())
def boxes(start,end):
    while start<end:
        size=int.from_bytes(rotated[start:start+4],'big');assert size>=8 and start+size<=end
        yield start,size,bytes(rotated[start+4:start+8]);start+=size
moov=next((p,n) for p,n,k in boxes(0,len(rotated)) if k==b'moov')
for p,n,k in boxes(moov[0]+8,sum(moov)):
    if k!=b'trak':continue
    children=list(boxes(p+8,p+n));mdia=next((a,b) for a,b,c in children if c==b'mdia')
    hdlr=next(a for a,b,c in boxes(mdia[0]+8,sum(mdia)) if c==b'hdlr')
    if rotated[hdlr+16:hdlr+20]!=b'vide':continue
    tkhd=next(a for a,b,c in children if c==b'tkhd');matrix=tkhd+8+(52 if rotated[tkhd+8]==1 else 40)
    rotated[matrix:matrix+36]=struct.pack('>9i',0,65536,0,-65536,0,0,0,0,1073741824)
    break
else:raise AssertionError('Missing fixture video track')
(root/'rotated.mp4').write_bytes(rotated)
run(['-i',str(root/'tagged.mp4'),'-an','-c:v','copy','-movflags','use_metadata_tags']+tags+[str(root/'silent.mp4')])
run(['-i',str(root/'tagged.mp4'),'-vn','-c:a','copy','-movflags','use_metadata_tags']+tags+[str(root/'audio-only.mp4')])
for p in root.glob('*.mp4'):
    info=json.loads(subprocess.check_output(['ffprobe','-v','quiet','-show_format','-show_streams','-of','json',str(p)]))
    assert p.stat().st_size<6*1024*1024
    assert b'PRIVATE_PHONE_TITLE' in p.read_bytes() and b'+12.3456+078.9012/' in p.read_bytes()
    if p.name=='rotated.mp4':assert any(abs(d.get('rotation',0))==90 for s in info['streams'] for d in s.get('side_data_list',[]))
    print(p.name,p.stat().st_size,'bytes; tagged streams:',[s['codec_type'] for s in info['streams']],flush=True)
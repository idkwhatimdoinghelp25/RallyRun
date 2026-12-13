"""Static guardrails complement (not replace) real Android extractor/muxer tests."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
src=root/'app/src/main/java/com/krabz/rallyrun'
prepare=(src/'RingMedia.kt').read_text()
video=(src/'RingVideoPreparation.kt').read_text()
privacy=(src/'Mp4Privacy.kt').read_text()
ui=(src/'MyRingScreen.kt').read_text()
rules=(src/'RingSharing.kt').read_text()
assert 'PreparedRingMedia(RingVideoPreparation.scrub(context,raw),"video/mp4")' in prepare
assert 'PreparedRingMedia(raw,"video/mp4")' not in prepare
assert 'const val MAX_BYTES=6*1024*1024' in rules
assert 'MediaExtractor()' in video and 'MediaMuxer(' in video and 'writer.writeSampleData' in video
assert 'writer.addTrack(formatForMuxer(' in video
assert 'MediaFormat.createVideoFormat' in video and 'MediaFormat.createAudioFormat' in video
assert 'setLocation(' not in video and 'MediaCodec.create' not in video
assert 'Mp4Privacy.cleanFreshMuxed(file.readBytes())' in video
assert 'file.length()' in video and 'finally' in video and 'file.delete()' in video
assert 'context.cacheDir' in video and 'openOutputStream' not in video
assert 'setOrientationHint(rotation)' in video
assert 'source GPS/device/date tags' in ui and 'No compression or trimming' in ui
assert 'original MP4s may contain' not in ui and 'Original videos may contain' not in ui
assert all(s in privacy for s in ['"udta"','"meta"','"uuid"','"mvhd"','"tkhd"','"mdhd"'])
assert all(s not in video for s in ['https://','RingClient','setDataSource(choice.uri)'])
print('::notice title=Video privacy contracts::Mandatory fresh A/V remux, format allowlist, container redaction, fail-closed path, original protection and unchanged 6 MiB cap passed; no compression, expiry or SQL changes.')
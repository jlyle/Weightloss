"""Puts the font inside web/index.src.html and writes the copy the app ships."""
import base64, pathlib
r = pathlib.Path(__file__).parent
f = base64.b64encode((r/'web/outfit.woff2').read_bytes()).decode()
out = (r/'web/index.src.html').read_text().replace('__FONT__', 'data:font/woff2;base64,'+f)
(r/'app/src/main/assets/index.html').write_text(out)
print('wrote', len(out), 'bytes')

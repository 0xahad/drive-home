from kokoro_onnx import Kokoro
import soundfile as sf, numpy as np, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
k=Kokoro('k.onnx','voices.bin')
L={'hello_0':'Welcome back, boss.','hello_1':'Welcome back, sir. Your Corolla is ready.','hello_morning':'Good morning, boss.','hello_afternoon':'Good afternoon, boss.','hello_evening':'Good evening, boss.','bye_0':'Goodbye, boss.','fuel_low':'Fuel is low, boss.'}
for n in range(-10,56): L[f'temp_{n}']='It is '+(f'minus {-n}' if n<0 else str(n))+(' degree' if abs(n)==1 else ' degrees')+' outside.'
def one(x):
    n,t=x; a,r=k.create(t,voice='bm_george',speed=.93,lang='en-gb'); a=a/np.abs(a).max()*.85
    sf.write(f'out/{n}.wav',a,r); subprocess.run(['ffmpeg','-v','error','-y','-i',f'out/{n}.wav','-c:a','libvorbis','-q:a','3',f'out/{n}.ogg'],check=True)
with ThreadPoolExecutor(3) as e: list(e.map(one,L.items()))

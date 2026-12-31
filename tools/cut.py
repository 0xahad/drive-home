from rembg import remove,new_session
from PIL import Image
im=Image.open('/tmp/pics/in.jpg').convert('RGB'); im=im.resize((im.width*2,im.height*2),Image.LANCZOS)
o=remove(im,session=new_session('isnet-general-use')); print(o.size,o.getchannel('A').getbbox()); o.save('/tmp/pics/cut.png')
b=Image.new('RGBA',o.size,(10,30,60,255)); b.alpha_composite(o); b.save('/tmp/pics/chk.png')

from PIL import Image, ImageDraw, ImageFilter
import numpy as np
im=Image.open('/tmp/pics/cut.png'); a=np.asarray(im).astype(float)
m=Image.new('L',im.size,0); d=ImageDraw.Draw(m)
d.polygon([(330,262),(520,128),(848,140),(790,285),(640,285)],fill=255)
d.polygon([(862,235),(905,150),(965,135),(1000,272),(975,272),(965,240),(880,240)],fill=255)
d.polygon([(985,145),(1060,160),(1135,232),(1110,262),(1030,270)],fill=255)
m=np.asarray(m.filter(ImageFilter.GaussianBlur(2)))/255.
rgb=a[...,:3]; lo=rgb.min(-1); sat=rgb.max(-1)-lo
w=np.clip((lo-95)/60,0,1)*np.clip((40-sat)/15,0,1)*m
tint=np.array([38,46,56.])
f=(rgb*.12+tint)
rgb=rgb*(1-w[...,None])+f*w[...,None]
al=Image.fromarray(a[...,3].astype('uint8')).filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(.8))
o=Image.fromarray(np.dstack([rgb,np.asarray(al)]).clip(0,255).astype('uint8'),'RGBA').crop((26,95,1257,741))
o.save('/home/user/drivehome/res/drawable-nodpi/my_car.webp',quality=90,method=6)

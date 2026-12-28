import sys,json,numpy as np,tensorflow as tf
n,size=sys.argv[1],int(sys.argv[2]); j=json.load(open(n+"/model.json")); raw=open(n+"/weights.bin","rb").read(); W={};o=0
for w in j["w"]:
    k=int(np.prod(w["shape"]));q=w.get("quantization");dt=np.dtype(q["dtype"] if q else w["dtype"]);a=np.frombuffer(raw,dt,k,o).reshape(w["shape"]);o+=k*dt.itemsize
    W[w["name"]]=a.astype("float32")*np.float32(q["scale"])+np.float32(q["min"]) if q else a
assert o==len(raw)
mc=j["modelTopology"]["model_config"]; m=tf.keras.models.model_from_json(json.dumps(mc))
miss=0
by={}
for k,v in W.items(): p=k.split("/"); by[(p[-2],p[-1])]=v
def walk(l):
    for x in l.layers:
        if hasattr(x,"layers"): walk(x)
        elif x.weights: x.set_weights([by[(x.name,w.name.split("/")[-1].split(":")[0])] for w in x.weights])
walk(m); m.compute_output_shape((1,size,size,3))
f=tf.function(lambda x:m(x,training=False),input_signature=[tf.TensorSpec([1,size,size,3],tf.float32)])
c=tf.lite.TFLiteConverter.from_concrete_functions([f.get_concrete_function()],m);c.optimizations=[tf.lite.Optimize.DEFAULT];b=c.convert()
open(n+".tflite","wb").write(b);print(n,len(b))

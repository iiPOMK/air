import json,base64,numpy as np,tensorflow as tf
j=json.load(open("m/model.json")); raw=open("m/weights.bin","rb").read(); W={}; o=0
for w in j["weightsManifest"][0]["weights"]:
    n=int(np.prod(w["shape"])); q=w.get("quantization")
    dt=np.dtype(q["dtype"] if q else w["dtype"]); a=np.frombuffer(raw,dt,n,o).reshape(w["shape"]); o+=n*dt.itemsize
    W[w["name"]]=a.astype("float32")*np.float32(q["scale"])+np.float32(q["min"]) if q else a
assert o==len(raw)
S=lambda v:base64.b64decode(v["s"]).decode()
@tf.function(input_signature=[tf.TensorSpec([1,224,224,3],tf.float32)])
def f(x):
    T={}
    for n in j["modelTopology"]["node"]:
        a=n.get("attr",{}); op=n["op"]; I=[T[i.split(":")[0]] for i in n.get("input",[]) if i[0]!="^"]
        ints=lambda k:[int(i) for i in a[k]["list"]["i"]]
        if op=="Placeholder": r=x
        elif op=="Const": r=tf.constant(W[n["name"]])
        elif op=="Mul": r=I[0]*I[1]
        elif op=="Sub": r=I[0]-I[1]
        elif op=="AddV2": r=I[0]+I[1]
        elif op in("_FusedConv2D","FusedDepthwiseConv2dNative","_FusedMatMul"):
            if op=="_FusedMatMul": r=tf.matmul(I[0],I[1])
            elif op=="_FusedConv2D": r=tf.nn.conv2d(I[0],I[1],ints("strides"),S(a["padding"]))
            else: r=tf.nn.depthwise_conv2d(I[0],I[1],ints("strides"),S(a["padding"]))
            k=2
            for fu in a["fused_ops"]["list"]["s"]:
                fu=base64.b64decode(fu).decode()
                if fu=="BiasAdd": r=r+I[k]; k+=1
                elif fu=="Relu6": r=tf.nn.relu6(r)
                elif fu=="Relu": r=tf.nn.relu(r)
                else: raise Exception(fu)
        elif op=="AvgPool": r=tf.nn.avg_pool2d(I[0],ints("ksize"),ints("strides"),S(a["padding"]))
        elif op=="Squeeze": r=tf.squeeze(I[0],ints("squeeze_dims"))
        elif op=="Softmax": r=tf.nn.softmax(I[0])
        elif op=="Identity": r=I[0]
        else: raise Exception(op)
        T[n["name"]]=r
    return T["Identity"]
c=tf.lite.TFLiteConverter.from_concrete_functions([f.get_concrete_function()])
c.optimizations=[tf.lite.Optimize.DEFAULT]
b=c.convert(); open("nsfw.tflite","wb").write(b); print("tflite bytes",len(b))

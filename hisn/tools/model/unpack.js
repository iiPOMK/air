// unpack the bundled model into plain files, plus reference outputs from the original
const fs=require("fs"),path=require("path"),d=path.resolve("x/package/dist/models/mobilenet_v2_mid")+"/";
fs.mkdirSync("m",{recursive:true});
const load=f=>{const m={exports:{}};new Function("module","exports","require","globalThis","window","self",fs.readFileSync(d+f,"utf8"))(m,m.exports,require,global,global,global);return m.exports.default??m.exports};
const j=load("model.min.js");
console.log(Object.keys(j),j.format,JSON.stringify(j.weightsManifest.map(w=>[w.paths,w.weights.length])));
const parts=["group1-shard1of2.min.js","group1-shard2of2.min.js"].map(f=>Buffer.from(load(f),"base64"));
console.log(parts.map(p=>p.length));
fs.writeFileSync("m/weights.bin",Buffer.concat(parts));
j.weightsManifest=[{paths:["weights.bin"],weights:j.weightsManifest.flatMap(w=>w.weights)}];
fs.writeFileSync("m/model.json",JSON.stringify(j));
console.log(JSON.stringify(j.signature||j.userDefinedMetadata||{}).slice(0,400));
const ops={};j.modelTopology.node.forEach(n=>ops[n.op]=(ops[n.op]||0)+1);console.log(ops);

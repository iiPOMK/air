const fs=require("fs"),path=require("path");const [name,n]=[process.argv[2],+process.argv[3]];const d=path.resolve("x/package/dist/models/"+name)+"/";
const load=f=>{const m={exports:{}};new Function("module","exports","require","globalThis","window","self",fs.readFileSync(d+f,"utf8"))(m,m.exports,require,global,global,global);return m.exports.default??m.exports};
const j=load("model.min.js");fs.mkdirSync(name,{recursive:true});
fs.writeFileSync(name+"/weights.bin",Buffer.concat([...Array(n)].map((_,i)=>Buffer.from(load(`group1-shard${i+1}of${n}.min.js`),"base64"))));
j.w=j.weightsManifest.flatMap(w=>w.weights);fs.writeFileSync(name+"/model.json",JSON.stringify(j));
console.log(name,j.format,j.modelTopology.keras_version,j.w.length,j.modelTopology.model_config.class_name);

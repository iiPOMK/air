// Writes res/values/verses.xml. Usage: node tools/verses.js <dir of the unpacked quran-json package>
// Verses are copied letter for letter from that package, never typed by hand.
const fs = require("fs"), path = require("path");
const quran = require(path.resolve(process.argv[2], "dist/quran.json"));
const verse = (s, a) => quran.find(x => x.id == s).verses.find(v => v.id == a).text;
const plain = t => t.normalize("NFD").replace(/[\u064B-\u065F\u0670\u06D6-\u06ED\u0610-\u061A\u0640]/g, "").replace(/ٱ/g, "ا");
function cut(text, from, to) {
  const w = text.split(" ");
  const find = (what, start) => {
    const n = what.split(" ").length;
    const i = w.findIndex((_, k) => k >= start && plain(w.slice(k, k + n).join(" ")) === what);
    if (i < 0) throw new Error(what + " is not in " + plain(text));
    return [i, i + n];
  };
  const start = from ? find(from, 0)[0] : 0;
  const end = to ? find(to, start)[1] : w.length;
  return w.slice(start, end).join(" ").replace(/^۞/, "").replace(/[\u06D6-\u06DB]+$/, "");
}
const list = [
  [cut(verse(96, 14)), "العلق 14"],
  [cut(verse(24, 30), null, "ازكى لهم"), "النور 30"],
  [cut(verse(55, 46)), "الرحمن 46"],
  [verse(79, 40) + " ۝ " + verse(79, 41), "النازعات 40-41"],
  [cut(verse(57, 4), "وهو معكم"), "الحديد 4"],
  [cut(verse(40, 19)), "غافر 19"],
  [cut(verse(65, 2), "ومن يتق"), "الطلاق 2"],
  [cut(verse(39, 53), null, "رحمة الله"), "الزمر 53"],
  [cut(verse(29, 69), null, "سبلنا"), "العنكبوت 69"],
  [cut(verse(11, 114), "ان الحسنت", "السيات"), "هود 114"],
];
fs.writeFileSync(path.join(__dirname, "../app/src/main/res/values/verses.xml"),
  '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by tools/verses.js from quran-json 3.1.2. Do not edit by hand. -->\n<resources>\n    <string-array name="verses">\n'
  + list.map(v => `        <item>${v.join("|")}</item>\n`).join("") + "    </string-array>\n</resources>\n");
for (const v of list) console.log(v.join(" | "));

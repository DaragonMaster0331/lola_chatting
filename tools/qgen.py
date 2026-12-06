import json, os
OUT = "C:/Lola/AI_demo/app/src/main/assets/content/questions"
TYPES = {"yn":"yes_no","open":"open","ch":"choice"}
class Topic:
    def __init__(self, topic):
        self.topic=topic; self.qs=[]; self.scs=[]
    def pid(self, i):
        return i if "." in i else f"{self.topic}.{i}"
    def q(self, id, lv, typ, t, s="", b="", n=None, slot=None, kw="", opts=None, tense="present", easy=None):
        d={"id":self.pid(id),"lv":lv,"type":TYPES[typ],"t":[x.strip() for x in t.split("|")]}
        if s: d["s"]=[x.strip() for x in s.split("|")]
        if b: d["b"]=[x.strip() for x in b.split("|")]
        if n: d["n"]={k:[self.pid(x) for x in (v.split() if isinstance(v,str) else v)] for k,v in n.items()}
        if slot: d["slot"]=slot
        if kw: d["kw"]=kw.split()
        if opts: d["opts"]=opts.split("|")
        if tense!="present": d["tense"]=tense
        if easy: d["easy"]=easy
        self.qs.append(d)
    def sc(self, id, title, lv, entry, w=1.0):
        self.scs.append({"id":self.pid(id),"title":title,"lv":lv,"entry":[self.pid(x) for x in entry.split()],"w":w})
    def save(self):
        json.dump({"topic":self.topic,"scenarios":self.scs,"questions":self.qs}, open(os.path.join(OUT,self.topic+".json"),"w",encoding="utf-8"), indent=1, ensure_ascii=False)
        print(self.topic, len(self.scs), len(self.qs))

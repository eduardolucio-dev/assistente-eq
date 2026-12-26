"""Compara as dependências do app (grupo:nome:versão, uma por linha) com o banco público OSV.
Uso: verificar-vulnerabilidades.py all.zip dependencias.txt  (sai com erro se achar algo ou se o controle falhar)
"""
import zipfile,json,sys,re
def ver(v): return [int(x) if x.isdigit() else x for x in re.split(r'[.\-+]',v)]
def cmp_key(v):
    # números antes de textos de pré-lançamento
    return [(1,x,'') if isinstance(x,int) else (0,0,x) for x in ver(v)]+[(0,1,'')]
def afetado(v,a):
    if v in a.get('versions',[]): return True
    for r in a.get('ranges',[]):
        if r['type']=='GIT': continue
        dentro=False
        for e in r['events']:
            if 'introduced' in e: dentro = dentro or e['introduced']=='0' or cmp_key(v)>=cmp_key(e['introduced'])
            elif 'fixed' in e and cmp_key(v)>=cmp_key(e['fixed']): dentro=False
            elif 'last_affected' in e and cmp_key(v)>cmp_key(e['last_affected']): dentro=False
        if dentro: return True
    return False
z=zipfile.ZipFile(sys.argv[1]); idx={}
for n in z.namelist():
    d=json.loads(z.read(n))
    if d.get('withdrawn'): continue
    for a in d.get('affected',[]): idx.setdefault(a['package']['name'],[]).append((d['id'],d.get('summary',''),a,d.get('modified')))
deps=[l.strip() for l in open(sys.argv[2]) if l.strip()]
achados=controle=0
print('avisos na base:',len(z.namelist()),'mais recente:',max(m for v in idx.values() for *_,m in v))
for d in deps+['CONTROLE com.squareup.okhttp3:okhttp:3.0.0']:
    ctl=d.startswith('CONTROLE'); g,a,v=d.replace('CONTROLE ','').split(':')
    for i,s,af,_ in idx.get(g+':'+a,[]):
        if afetado(v,af):
            print('CONTROLE ok' if ctl else 'VULNERAVEL',d,i,s)
            controle+=ctl; achados+=not ctl
print('dependências verificadas:',len(deps))
sys.exit(1 if achados or not controle or not deps else 0)

"""Check calculator history wheel scrolling and recall through real HUD mouse input."""
import argparse
import json
import pathlib
import time
import urllib.request


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--config',type=pathlib.Path,required=True)
    parser.add_argument('--port',type=int,required=True)
    parser.add_argument('--target',required=True)
    parser.add_argument('--output',type=pathlib.Path,required=True)
    args=parser.parse_args()
    token=json.loads(args.config.read_text())['token']
    def req(path,data=None):
        request=urllib.request.Request(f'http://127.0.0.1:{args.port}'+path,data=None if data is None else json.dumps(data).encode(),
            headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'})
        with urllib.request.urlopen(request,timeout=20) as response:return json.load(response)
    def ui():return req('/state')['calculator']['ui']
    shots=[];stamp=time.strftime('%Y%m%d-%H%M%S')
    def shot(name):
        time.sleep(.2)
        p=req('/screenshot',{'fileName':f'calculator-history-{stamp}-{len(shots):02d}-{name}.png'})['path']
        shots.append(p);print(p,flush=True)
    def mouse(x,y,event='click',name='input',**extra):
        s=ui()
        req('/mouse',dict(event=event,x=s['x']+x*s['scale'],y=s['y']+y*s['scale'],button=0,**extra))
        shot(name)
    def history():
        s=ui();mouse(s['historyButtonX']+12,s['historyButtonY']+12,name='toggle-history');time.sleep(.3)
    def clear():
        s=ui();mouse(330-s['historyListX']-29,s['historyListY']-26,name='clear-history')
    h=req('/health');assert pathlib.Path(h['settings']).resolve()==args.config.resolve()
    s=req('/state')
    version=next(line.split('=',1)[1] for line in pathlib.Path('gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert s['scaffold']['version']==version and s['scaffold']['minecraftVersion']==args.target
    if not s['connected']:
        req('/action',{'action':'openWorld','world':'floyd-mob-esp-test'})
        for _ in range(80):
            if req('/state')['connected']:break
            time.sleep(.2)
    assert req('/state')['server']['singleplayer']
    req('/action',{'action':'setModuleEnabled','module':'calculator','enabled':True})
    req('/screen',{'screen':'chat'});shot('open')
    if not ui()['historyOpen']:history()
    clear();history()
    inset=ui()['historyListX'];width=(330-28-12)/4
    def key(row,col,name):mouse(inset+col*(width+4)+width/2,160+row*54+25,name=name)
    key(0,2,'clear-entry');key(4,0,'one');key(4,3,'plus');key(4,0,'one-again')
    for i in range(12):key(5,3,'calculate-'+str(i))
    assert len(req('/state')['calculator']['history'])==12
    history();assert ui()['scrollOffset']==0
    top=ui()
    mouse(100,top['historyListY']+30,event='scroll',amount=-.5,name='fractional-scroll')
    assert ui()['scrollOffset']==27
    mouse(100,top['historyListY']+30,event='scroll',amount=-100,name='oldest')
    bottom=ui();assert bottom['scrollOffset']==bottom['maxScroll'] and bottom['visibleEntries'][0]['index']>=4
    mouse(360,top['historyListY']+30,event='scroll',amount=1,name='outside-history')
    assert ui()['scrollOffset']==bottom['scrollOffset']
    entry=bottom['visibleEntries'][0]
    mouse(entry['x']+40,entry['y']+entry['height']/2,name='recall-older-result')
    assert not ui()['historyOpen'] and ui()['display']==entry['result']
    history();assert ui()['scrollOffset']==0
    mouse(100,ui()['historyListY']+30,event='scroll',amount=-100,name='bottom-again')
    clear();assert ui()['scrollOffset']==0 and ui()['maxScroll']==0 and not ui()['visibleEntries']
    final=req('/state')
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.write_text(json.dumps(dict(scaffold=final['scaffold'],server=final['server'],top=top,bottom=bottom,
        recalled=entry,final=final['calculator'],screenshots=shots),indent=2))
    print('PASS: 12 entries, fractional wheel scrolling, oldest boundary, outside input, older recall, reopen and clear')


if __name__=='__main__':main()

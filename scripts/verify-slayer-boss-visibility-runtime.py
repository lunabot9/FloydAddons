"""Exercise Slayer owner labels and actual rendering in an offline development client."""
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
    config=json.loads(args.config.read_text())
    def req(path,data=None):
        request=urllib.request.Request(f'http://127.0.0.1:{args.port}'+path,data=None if data is None else json.dumps(data).encode(),
            headers={'Authorization':'Bearer '+config['token'],'Content-Type':'application/json'})
        with urllib.request.urlopen(request,timeout=20) as response:return json.load(response)
    def wait(predicate):
        for _ in range(80):
            result=predicate()
            if result:return result
            time.sleep(.2)
        raise AssertionError('Client condition timed out')
    shots=[]
    stamp=time.strftime('%Y%m%d-%H%M%S')
    def shot(name):
        time.sleep(.4)
        path=req('/screenshot',{'fileName':f'slayer-visibility-{stamp}-{name}.png'})['path']
        shots.append(path);print(path,flush=True)
    def feature():return req('/state')['hideOthersSlayerBosses']
    module='hide others slayer bosses'
    health=req('/health')
    assert pathlib.Path(health['settings']).resolve()==args.config.resolve()
    initial=req('/state')
    version=next(line.split('=',1)[1] for line in pathlib.Path('gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert initial['scaffold']['version']==version and initial['scaffold']['minecraftVersion']==args.target
    assert any(c['name']=='Hiders' and any(m['name']=='Hide Others Slayer Bosses' for m in c['modules']) for c in initial['modules']['categories'])
    if not initial['connected']:
        req('/action',{'action':'openWorld','world':'floyd-mob-esp-test'})
        wait(lambda:req('/state')['connected'])
    assert req('/state')['server']['singleplayer']
    req('/action',{'action':'setModuleEnabled','module':module,'enabled':False})
    req('/action',{'action':'setModuleEnabled','module':'sack tracker','enabled':False})
    req('/screen',{'screen':'close'})
    req('/action',{'action':'slayerBossVisibilityFixture'})
    req('/look',{'yaw':180,'pitch':-6})
    shot('disabled')
    ids=req('/state')['slayerBossVisibilityFixture']
    req('/action',{'action':'setModuleEnabled','module':module,'enabled':True})
    wait(lambda:len(feature()['bosses'])==2)
    hidden={ids[k] for k in ['otherBoss','otherOwner','otherHealth']}
    state=feature()
    assert set(state['hiddenEntityIds'])==hidden,state
    wait(lambda:hidden.issubset(set(feature()['suppressedEntityIds'])))
    shot('other-hidden-own-visible')
    enabled=feature()
    req('/action',{'action':'slayerBossVisibilityOwner','own':True})
    wait(lambda:not feature()['hiddenEntityIds'])
    shot('both-owned-visible')
    req('/action',{'action':'slayerBossVisibilityOwner','own':False})
    wait(lambda:set(feature()['hiddenEntityIds'])==hidden)
    req('/action',{'action':'setModuleEnabled','module':module,'enabled':False})
    assert not feature()['hiddenEntityIds']
    shot('disabled-restored')
    req('/action',{'action':'setModuleEnabled','module':module,'enabled':True})
    wait(lambda:set(feature()['hiddenEntityIds'])==hidden)
    req('/action',{'action':'slayerBossVisibilityClear'})
    wait(lambda:not feature()['hiddenEntityIds'])
    final=req('/state')
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.write_text(json.dumps(dict(scaffold=final['scaffold'],server=final['server'],fixture=ids,
        enabled=enabled,final=final['hideOthersSlayerBosses'],screenshots=shots),indent=2))
    print('PASS: Hiders module, own boss visible, other body and holograms culled, owner changes, toggle and despawn cleanup')


if __name__=='__main__':main()

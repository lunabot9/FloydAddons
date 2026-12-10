"""Verify updated sacks, Supercraft, and custom entity models in the offline client."""
import argparse
import json
import pathlib
import time
import urllib.request


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--config', type=pathlib.Path, required=True)
    parser.add_argument('--port', type=int, required=True)
    parser.add_argument('--target', required=True)
    parser.add_argument('--output', type=pathlib.Path, required=True)
    parser.add_argument('--copper-only', action='store_true')
    args = parser.parse_args()
    config = json.loads(args.config.read_text())

    def req(path, data=None):
        request = urllib.request.Request(f'http://127.0.0.1:{args.port}' + path,
            data=None if data is None else json.dumps(data).encode(),
            headers={'Authorization': 'Bearer ' + config['token'], 'Content-Type': 'application/json'})
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)

    def wait(predicate):
        for _ in range(80):
            value = predicate()
            if value:
                return value
            time.sleep(.5)
        raise AssertionError('Runtime condition timed out')

    screenshots = []
    stamp = time.strftime('%Y%m%d-%H%M%S')

    def shot(name):
        time.sleep(.3)
        path = req('/screenshot', {'fileName': f'sack-update-{stamp}-{name}.png'})['path']
        screenshots.append(path)
        print(path, flush=True)

    health = req('/health')
    assert pathlib.Path(health['settings']).resolve() == args.config.resolve()
    state = req('/state')
    version = next(line.split('=', 1)[1] for line in pathlib.Path('gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert state['scaffold']['version'] == version
    assert state['scaffold']['minecraftVersion'] == args.target
    if not state['connected']:
        req('/action', {'action': 'openWorld', 'world': 'floyd-mob-esp-test'})
        wait(lambda: req('/state')['connected'])
    assert req('/state')['server']['singleplayer'], 'Offline test world required'
    if args.copper_only:
        req('/action', {'action': 'sackSupercraftFixture', 'scenario': 'COPPER', 'intoSacks': True})
        shot('copper-sack')
        state = req('/state')
        left = (state['window']['scaledWidth'] - 176) // 2
        top = (state['window']['scaledHeight'] - 222) // 2
        for column, item in enumerate(['ENCHANTED_COPPER_INGOT', 'ENCHANTED_COPPER_BLOCK']):
            if item not in req('/state')['sackTracker']['tracked']:
                req('/mouse', {'event': 'click', 'x': left + 34 + column * 18,
                    'y': top + 44, 'button': 0, 'shift': True, 'coordinateSpace': 'gui'})
                shot('track-' + item.lower())
        tracker = req('/state')['sackTracker']
        assert tracker['amounts']['ENCHANTED_COPPER_INGOT'] == 321, tracker
        assert tracker['amounts']['ENCHANTED_COPPER_BLOCK'] == 7, tracker
        req('/screen', {'screen': 'close'})
        shot('copper-tracked-hud')
        req('/action', {'action': 'sackSupercraftStart', 'sack': 'Enchanted Mining'})
        wait(lambda: req('/state')['sackSupercraft']['phase'] == 'IDLE')
        state = req('/state')
        fixture = state['sackSupercraftFixture']
        assert fixture['crafts'] == 2 and fixture['invalidClicks'] == 0, fixture
        assert fixture['stock']['ENCHANTED_COPPER_INGOT'] == 1, fixture
        assert fixture['stock']['ENCHANTED_COPPER_BLOCK'] == 9, fixture
        shot('copper-crafted')
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(dict(scaffold=state['scaffold'], server=state['server'],
            tracker=tracker, supercraft=state['sackSupercraft'], fixture=fixture, screenshots=screenshots), indent=2))
        print('PASS: Shift-click both copper tiers; two copper blocks crafted; no invalid clicks')
        return
    req('/action', {'action': 'sackSupercraftFixture', 'scenario': 'NEW_FISHING_DROPS'})
    shot('fishing-sack')
    state = req('/state')
    # Generic 9x6 chest: slot 10, 11, 12, in GUI coordinates.
    left = (state['window']['scaledWidth'] - 176) // 2
    top = (state['window']['scaledHeight'] - 222) // 2
    for column, item in enumerate(['INK_SPLAT', 'GLISTENING_SCALE', 'HYDRA_HEART']):
        if item not in req('/state')['sackTracker']['tracked']:
            req('/mouse', {'event': 'click', 'x': left + 26 + column * 18 + 8,
                'y': top + 36 + 8, 'button': 0, 'shift': True, 'coordinateSpace': 'gui'})
            shot('track-' + item.lower())
    tracker = req('/state')['sackTracker']
    assert all(tracker['amounts'].get(k) == v for k, v in {'INK_SPLAT': 321, 'GLISTENING_SCALE': 42, 'HYDRA_HEART': 7}.items())
    req('/screen', {'screen': 'close'})
    shot('tracked-hud')
    req('/action', {'action': 'sackSupercraftFixture', 'scenario': 'NEW_ENCHANTED_FISHING', 'intoSacks': True})
    shot('enchanted-fishing')
    req('/action', {'action': 'sackSupercraftStart', 'sack': 'Enchanted Fishing'})
    wait(lambda: req('/state')['sackSupercraft']['phase'] == 'IDLE')
    state = req('/state')
    fixture = state['sackSupercraftFixture']
    assert fixture['crafts'] == 6 and fixture['invalidClicks'] == 0, fixture
    for item in ['ENCHANTED_COOKED_PUFFERFISH', 'ENCHANTED_COOKED_TROPICAL_FISH', 'ENCHANTED_INK_PUDDLE']:
        assert fixture['stock'][item] == 2, fixture
    shot('crafted-new-tiers')
    req('/screen', {'screen': 'close'})
    req('/action', {'action': 'setModuleEnabled', 'module': 'skyblock pack disabler', 'enabled': True})
    model = 'hypixel_skyblock:entity/gold_golem/body'
    req('/chat', {'message': '/item replace entity @s hotbar.0 with minecraft:leather_boots[minecraft:item_model="' + model + '"]'})
    shot('golem-body-carrier')
    req('/hotbar', {'slot': 0})
    state = req('/state')
    item = state['hotbar'][0]['item']
    assert item['id'] == 'minecraft:leather_boots' and item['renderedItemModel'] == model, item
    shot('preserved-golem-model')
    # Static assembly of real server-pack parts. This checks geometry, not live mob AI.
    req('/action', {'action': 'setModuleEnabled', 'module': 'sack tracker', 'enabled': False})
    x, y, z = (state['player'][axis] for axis in ['x', 'y', 'z'])
    req('/chat', {'message': '/kill @e[tag=floyd_golem_proof]'})
    shot('clear-old-golem-fixture')
    for part, dx, dy in [('body', 0, 0), ('head', 0, 0), ('arm_left', 1.3, 0),
                         ('arm_right', -1.3, 0), ('leg_left', .55, -1.5), ('leg_right', -.55, -1.5)]:
        nbt = ('{Tags:["floyd_golem_proof"],item:{id:"minecraft:leather_boots",count:1,components:{'
               '"minecraft:item_model":"hypixel_skyblock:entity/gold_golem/' + part + '"}},'
               'transformation:{translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],'
               'scale:[3f,3f,3f],right_rotation:[0f,0f,0f,1f]},item_display:"fixed"}')
        req('/chat', {'message': f'/summon minecraft:item_display {x+dx} {y+1+dy} {z+6} ' + nbt})
        shot('golem-' + part)
    req('/look', {'yaw': 0, 'pitch': 0})
    shot('golem-geometry')
    state = req('/state')
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(scaffold=state['scaffold'], server=state['server'], tracker=tracker,
        supercraft=state['sackSupercraft'], fixture=fixture, golemCarrier=item, screenshots=screenshots), indent=2))
    req('/action', {'action': 'setModuleEnabled', 'module': 'sack tracker', 'enabled': True})
    print('PASS: Shift-click new drops; six confirmed crafts; golem carrier retains custom model')


if __name__ == '__main__':
    main()

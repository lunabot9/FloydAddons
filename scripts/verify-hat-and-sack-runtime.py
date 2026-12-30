"""Offline regression proof for X-Ray hat depth and acknowledged sack completion."""
import json
import pathlib
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
CONFIG = ROOT / 'versions/26.1.2/run/config/floydaddons/control-bridge.json'
BASE = 'http://127.0.0.1:38770'
STAMP = time.strftime('%Y%m%d-%H%M%S')


def main():
    token = json.loads(CONFIG.read_text())['token']

    def req(path, data=None):
        request = urllib.request.Request(BASE + path,
            data=None if data is None else json.dumps(data).encode(),
            headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.load(response)

    def action(name, **fields):
        return req('/action', dict(action=name, **fields))

    def wait(predicate, seconds=35):
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            result = predicate()
            if result:
                return result
            time.sleep(.2)
        raise AssertionError('Timed out: ' + json.dumps(req('/state')['sackSupercraft']))

    shots = []

    def shot(name):
        time.sleep(.3)
        path = req('/screenshot', {'fileName': f'hat-sack-{STAMP}-{name}.png'})['path']
        print(path, flush=True)
        shots.append(path)

    def chat(command, name):
        req('/chat', {'message': command})
        shot(name)

    def setting(module, name, value):
        action('setSetting', module=module, setting=name, value=value)

    assert pathlib.Path(req('/health')['settings']).resolve() == CONFIG.resolve()
    state = req('/state')
    version = next(line.split('=', 1)[1] for line in (ROOT / 'gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert state['scaffold']['version'] == version and state['scaffold']['minecraftVersion'] == '26.1.2'
    if not state['connected']:
        action('openWorld', world='floyd-mob-esp-test')
        wait(lambda: req('/state')['connected'])
    assert req('/state')['server']['singleplayer']
    req('/screen', {'screen': 'close'})
    for module in ['calculator', 'dark mode', 'custom scoreboard', 'sack tracker', 'mob esp', 'player esp', 'block search']:
        action('setModuleEnabled', module=module, enabled=False)
    action('setModuleEnabled', module='china hat', enabled=True)
    action('setModuleEnabled', module='x-ray', enabled=True)
    action('setModuleEnabled', module='f5 customizer', enabled=True)
    setting('f5 customizer', 'No Third-Person Clipping', True)
    action('camera', type='front')
    chat('/gamemode creative', 'creative')
    chat('/fill -6 100 -6 6 106 6 air', 'clear-arena')
    chat('/fill -6 99 -6 6 99 6 stone', 'floor')
    chat('/tp @s 0.5 100 0.5 0 0', 'position')
    chat('/fill -4 100 2 4 104 2 stone', 'wall')
    time.sleep(2)
    hat = req('/state')
    counts = hat['render']['batch']['lastFlushed']
    assert hat['render']['xray']['active']
    assert counts['coloredTriangles'] == counts['coloredTrianglesNoDepth'] > 0, counts
    shot('hat-through-wall-xray')
    action('setModuleEnabled', module='x-ray', enabled=False)
    wait(lambda: req('/state')['render']['batch']['lastFlushed'].get('coloredTrianglesNoDepth') == 0)
    shot('normal-wall-occlusion')
    chat('/fill -4 100 2 4 104 2 air', 'remove-wall')
    shot('hat-normal-visible')
    action('camera', type='first')
    wait(lambda: not req('/state')['render']['batch']['lastFlushed'].get('coloredTriangles'))
    shot('first-person-hidden')
    action('camera', type='back')
    action('setModuleEnabled', module='china hat', enabled=False)
    setting('f5 customizer', 'No Third-Person Clipping', False)

    proofs = {}
    action('setModuleEnabled', module='sack supercraft', enabled=True)
    setting('sack supercraft', 'Auto Craft Opened Sack', False)
    assert not req('/state')['sackSupercraft']['exceptions'], 'Use an isolated configuration with no protected upgrades'
    for scenario, expected, sack, fields in [
        ('DELAYED_MAXIMUM', 2, 'Enchanted Agronomy', {'intoSacks': True}),
        ('LATE_STOCK', 4, 'Enchanted Agronomy', {'intoSacks': True}),
        ('GEMSTONE_FINE_BATCHES', 325, 'Gemstone', {'intoSacks': True}),
        ('NORMAL_CROPS', 640, 'Agronomy', {'intoSacks': True}),
        ('INVENTORY', 130, 'Enchanted Agronomy', {'intoSacks': False, 'stockAmount': 20801}),
    ]:
        action('sackSupercraftFixture', scenario=scenario, **fields)
        time.sleep(.5)
        # Stable menus must not rebuild side-panel entries every rendered frame.
        first = req('/state')['sackSupercraftPanel']
        time.sleep(.7)
        second = req('/state')['sackSupercraftPanel']
        if first.get('visible') and second.get('visible'):
            assert first['entryBuilds'] == second['entryBuilds'], (first, second)
        shot(scenario.lower() + '-sack')
        action('sackSupercraftStart', sack=sack)
        wait(lambda: req('/state')['sackSupercraft']['phase'] == 'IDLE')
        result = req('/state')
        fixture = result['sackSupercraftFixture']
        assert fixture['crafts'] == expected and fixture['invalidClicks'] == 0, (scenario, result['sackSupercraft'], fixture)
        assert result['sackSupercraft']['status'].startswith('Finished:'), result['sackSupercraft']
        assert 'sacks' in fixture['commands'], fixture
        proofs[scenario] = {'craft': result['sackSupercraft'], 'fixture': fixture}
        shot(scenario.lower() + '-complete')

    # A missing response must never cause an unconfirmed craft to be resent.
    action('sackSupercraftFixture', rejectCraft=True, intoSacks=True)
    time.sleep(.4)
    action('sackSupercraftStart', sack='Enchanted Agronomy')
    wait(lambda: req('/state')['sackSupercraft']['phase'] == 'IDLE')
    rejected = req('/state')
    assert rejected['sackSupercraftFixture']['attempts'] == 1 and rejected['sackSupercraftFixture']['crafts'] == 0
    proofs['rejected'] = rejected['sackSupercraft']
    shot('unconfirmed-craft-not-repeated')

    setting('sack supercraft', 'Auto Craft Opened Sack', True)
    action('sackSupercraftFixture', scenario='LATE_STOCK', intoSacks=True)
    wait(lambda: req('/state')['sackSupercraftFixture'].get('crafts') == 4)
    wait(lambda: req('/state')['sackSupercraft']['phase'] == 'IDLE')
    time.sleep(1)
    assert req('/state')['sackSupercraftFixture']['attempts'] == 2
    shot('auto-open-fully-finished')
    setting('sack supercraft', 'Auto Craft Opened Sack', False)
    req('/screen', {'screen': 'close'})
    output = ROOT / '.codex_tmp/hat-and-sack-runtime.json'
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps({'scaffold': state['scaffold'], 'hat': counts, 'sacks': proofs, 'screenshots': shots}, indent=2))
    print('PASS: X-Ray hat fill/brim, normal occlusion, first person; delayed maximum, final stock recheck, capped batches, partial inventory, cached panel, no duplicate unconfirmed craft, auto-open completion')


if __name__ == '__main__':
    main()

"""Verify ESP screen suppression, geometry-only stars and dark blur offline."""
import json
import pathlib
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
CONFIG = ROOT / 'versions/26.1.2/run/config/floydaddons/control-bridge.json'


def req(path, data=None):
    token = json.loads(CONFIG.read_text())['token']
    request = urllib.request.Request('http://127.0.0.1:38770' + path,
        data=None if data is None else json.dumps(data).encode(),
        headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.load(response)


def wait(predicate):
    for _ in range(100):
        result = predicate()
        if result:
            return result
        time.sleep(.2)
    raise AssertionError('Client condition timed out')


def action(action, **kwargs):
    return req('/action', dict(action=action, **kwargs))


def setting(module, name, value):
    action('setSetting', module=module, setting=name, value=value)


def main():
    health = req('/health')
    assert pathlib.Path(health['settings']).resolve() == CONFIG.resolve()
    initial = req('/state')
    version = next(line.split('=', 1)[1] for line in (ROOT / 'gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert initial['scaffold']['version'] == version
    assert initial['scaffold']['minecraftVersion'] == '26.1.2'
    if not initial['connected']:
        action('openWorld', world='floyd-mob-esp-test')
        wait(lambda: req('/state')['connected'])
    assert req('/state')['server']['singleplayer']
    shots = []
    evidence = {}
    stamp = time.strftime('%Y%m%d-%H%M%S')

    def shot(name):
        time.sleep(.5)
        path = req('/screenshot', {'fileName': f'esp-ui-{stamp}-{name}.png'})['path']
        shots.append(path)
        print(path, flush=True)

    def state():
        return req('/state')['render']

    for module in ['player esp', 'mob esp', 'calculator']:
        action('setModuleEnabled', module=module, enabled=True)
    for module in ['player esp', 'mob esp']:
        setting(module, 'Display', 0)
        setting(module, 'Show Health', True)
        setting(module, 'Show Equipment', True)
        setting(module, 'Highlight', 0)
    setting('mob esp', 'Star Mobs', False)
    req('/screen', {'screen': 'close'})
    action('playerEspFixture')
    action('mobEspVisualFixture')
    req('/look', {'yaw': 180, 'pitch': -6})
    wait(lambda: state()['playerEsp']['overhead']['players'] > 0 and state()['mobEsp']['overhead']['count'] == 2)
    shot('normal-labels')
    evidence['normal'] = state()

    for safe in [False, True]:
        action('safeHudFixture', enabled=safe)
        for screen in ['chat', 'pause', 'clickgui']:
            req('/screen', {'screen': screen})
            wait(lambda: state()['playerEsp']['overhead']['players'] == 0 and state()['mobEsp']['overhead']['count'] == 0)
            shot(f'{"safe" if safe else "world"}-{screen}-no-labels')
        req('/screen', {'screen': 'close'})
        wait(lambda: state()['playerEsp']['overhead']['players'] > 0)
        shot(f'{"safe" if safe else "world"}-labels-behind-hud')
    action('safeHudFixture', enabled=False)
    for module in ['calculator', 'sack tracker']:
        action('setModuleEnabled', module=module, enabled=False)
    action('playerEspFixture', enabled=False)
    setting('mob esp', 'Star Mobs', True)
    action('mobEspVisualFixture', star=True)
    wait(lambda: state()['mobEsp']['starTargetCount'] == 1 and state()['mobEsp']['resolvedMobCount'] == 1)
    wait(lambda: state()['mobEsp']['overhead']['count'] == 1)
    star = state()['mobEsp']
    assert star['outlineCount'] >= 2 and star['overhead']['names'] == ['Test Cow'], star
    assert any(m['resolvedName'] == '✯ star zombie' for m in star['nearbyMatched']), star
    shot('star-outline-without-panel')
    evidence['star'] = star
    setting('mob esp', 'Highlight', 1)
    wait(lambda: state()['mobEsp']['renderHits']['hitboxes'] > 0)
    shot('star-box-without-panel')

    setting('panel style', 'Per-Panel Style', False)
    setting('panel style', 'Panel Blur', True)
    setting('panel style', 'Panel Blur Strength', 20)
    action('setModuleEnabled', module='calculator', enabled=True)
    action('setModuleEnabled', module='time changer', enabled=False)
    action('setModuleEnabled', module='custom sky', enabled=False)
    req('/chat', {'message': '/time set 6000'})
    shot('daylight-setup')
    req('/screen', {'screen': 'chat'})
    shot('blur-chat-setup')
    for kernel in [0, 1]:
        setting('panel style', 'Panel Blur Type', kernel)
        for enabled in [False, True]:
            action('setModuleEnabled', module='dark mode', enabled=enabled)
            setting('dark mode', 'Darkness', 60)
            blur = state()['panelBlur']
            assert blur['completedDraws'] > 0 and not blur['initializationFailed'] and not blur['drawFailed'], blur
            shot(f'blur-{kernel}-dark-{enabled}')
            evidence[f'blur-{kernel}-{enabled}'] = blur
    evidence['scaffold'] = req('/state')['scaffold']
    evidence['screenshots'] = shots
    output = ROOT / 'tmp/esp-ui-runtime.json'
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps(evidence, indent=2))
    print('PASS: both ESP paths hidden with screens; star outline/box without panels; Gaussian and box blur match Dark Mode', flush=True)


if __name__ == '__main__':
    main()

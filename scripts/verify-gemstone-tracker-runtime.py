"""Verify gemstone tracking via real offline system-chat packets and a world reload."""
import argparse
import json
import pathlib
import time
import urllib.request
import urllib.error


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--config', type=pathlib.Path, required=True)
    parser.add_argument('--port', type=int, required=True)
    parser.add_argument('--target', required=True)
    parser.add_argument('--output', type=pathlib.Path, required=True)
    args = parser.parse_args()
    token = json.loads(args.config.read_text())['token']

    def req(path, data=None):
        request = urllib.request.Request(f'http://127.0.0.1:{args.port}{path}',
            data=None if data is None else json.dumps(data).encode(),
            headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
        with urllib.request.urlopen(request, timeout=10 if path == '/state' else 30) as response:
            return json.load(response)

    def wait(predicate, seconds=60):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            try:
                result = predicate()
            except (TimeoutError, urllib.error.URLError):
                result = None
            if result:
                return result
            time.sleep(.25)
        raise AssertionError('Client condition timed out')

    def action(name, **data):
        return req('/action', dict(action=name, **data))

    def state():
        return req('/state')['render']['gemstoneTracker']

    module = 'gemstone tracker'
    shots = []
    stamp = time.strftime('%Y%m%d-%H%M%S')

    def shot(name):
        time.sleep(.4)
        path = req('/screenshot', {'fileName': f'gemstone-{stamp}-{name}.png'})['path']
        shots.append(path)
        print(path, flush=True)

    def tell(payload, name):
        req('/chat', {'message': '/tellraw @s ' + json.dumps(payload, ensure_ascii=False)})
        shot(name)

    def setting(name, value):
        action('setSetting', module=module, setting=name, value=value)

    health = req('/health')
    assert pathlib.Path(health['settings']).resolve() == args.config.resolve()
    initial = req('/state')
    version = next(line.split('=', 1)[1] for line in pathlib.Path('gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
    assert initial['scaffold']['version'] == version
    assert initial['scaffold']['minecraftVersion'] == args.target
    assert any(c['name'] == 'Render' and any(m['name'] == 'Gemstone Tracker' for m in c['modules']) for c in initial['modules']['categories'])
    if not initial['connected']:
        action('openWorld', world='floyd-mob-esp-test')
        wait(lambda: req('/state')['connected'])
    assert req('/state')['server']['singleplayer']
    calculator_enabled = next(m['enabled'] for c in initial['modules']['categories'] for m in c['modules'] if m['name'] == 'Calculator')
    action('setModuleEnabled', module='calculator', enabled=False)
    req('/screen', {'screen': 'close'})
    action('setModuleEnabled', module=module, enabled=False)
    action('setModuleEnabled', module=module, enabled=True)
    setting('Use NPC Price', True)
    setting('Pause When Idle', False)
    setting('Reset After Idle', 1800)
    setting('Gemstone Quality', 2)
    assert not state()['visible']

    tell({'text': 'PRISTINE! You found ☘ Flawed Peridot Gemstone x20!'}, 'pristine')
    wait(lambda: state()['roughCounts'].get('Peridot') == 1600)
    assert state()['coins'] == 9600
    sack = {'text': '[Sacks] +100 items. (Last 5s.)', 'hover_event': {'action': 'show_text',
        'value': {'text': 'Added items:\n+80 Rough Peridot Gemstone (Gemstone Sack)\n+20 Flawed Peridot Gemstone (Gemstone Sack)'}}}
    tell(sack, 'rough-sack')
    wait(lambda: state()['roughCounts'].get('Peridot') == 1680)
    before = state()
    assert before['coins'] == 10080 and before['visible']
    assert before['coinsPerHour'] > 0 and before['gemsPerHour'] > 0
    tell(sack, 'duplicate-ignored')
    assert state()['roughCounts'] == {'Peridot': 1680}

    action('disconnect')
    wait(lambda: not req('/state')['connected'])
    assert state()['active'] and state()['coins'] == before['coins']
    action('openWorld', world='floyd-mob-esp-test')
    wait(lambda: req('/state')['connected'])
    req('/screen', {'screen': 'close'})
    after = state()
    assert after['roughCounts'] == before['roughCounts']
    assert after['elapsedSeconds'] > before['elapsedSeconds']
    shot('world-reload-preserved')

    tell({'text': 'PRISTINE! You found ❤ Flawed Ruby Gemstone x10!'}, 'mixed-gems')
    wait(lambda: state()['roughCounts'].get('Ruby') == 800)
    assert state()['coins'] == 12480
    setting('Gemstone Quality', 1)
    assert state()['coins'] == 12480 and state()['quality'] == 'Flawed'
    setting('Gemstone Quality', 2)
    setting('Use NPC Price', False)
    # Clear transient command messages before the visual proof, keeping the tracker running.
    time.sleep(11)
    assert state()['coins'] >= 12480
    shot('custom-panel')
    active = state()
    setting('Use NPC Price', True)
    setting('Reset After Idle', 5)
    wait(lambda: not state()['active'], seconds=10)
    assert not state()['visible'] and state()['coins'] == 0
    shot('idle-cleared')
    tell({'text': 'PRISTINE! You found ☘ Flawed Peridot Gemstone x1!'}, 'new-session')
    wait(lambda: state()['roughCounts'].get('Peridot') == 80)
    assert state()['coins'] == 480
    action('runSettingAction', module=module, setting='Reset Session')
    assert not state()['active'] and not state()['visible']
    shot('manual-reset')
    setting('Pause When Idle', True)
    tell({'text': 'PRISTINE! You found ☘ Flawed Peridot Gemstone x1!'}, 'pause-start')
    wait(lambda: state()['paused'], seconds=10)
    paused = state()
    assert paused['visible'] and paused['coins'] == 480 and paused['elapsedSeconds'] == 5
    # Let chat fade while confirming hourly rates and session time remain frozen.
    time.sleep(6)
    frozen = state()
    assert frozen['elapsedSeconds'] == 5 and frozen['coinsPerHour'] == paused['coinsPerHour']
    shot('idle-paused')
    action('disconnect')
    wait(lambda: not req('/state')['connected'])
    assert state()['paused'] and state()['elapsedSeconds'] == 5
    action('openWorld', world='floyd-mob-esp-test')
    wait(lambda: req('/state')['connected'])
    req('/screen', {'screen': 'close'})
    assert state()['paused'] and state()['coins'] == 480 and state()['elapsedSeconds'] == 5
    shot('paused-world-reload')
    tell({'text': 'PRISTINE! You found ☘ Flawed Peridot Gemstone x1!'}, 'pause-resumed')
    resumed = state()
    assert not resumed['paused'] and resumed['roughCounts'] == {'Peridot': 160}
    assert resumed['coins'] == 960 and 5 <= resumed['elapsedSeconds'] < 7
    wait(lambda: state()['paused'], seconds=10)
    setting('Pause When Idle', False)
    assert not state()['active'] and not state()['visible']
    shot('pause-off-resets')
    setting('Reset After Idle', 60)
    setting('Use NPC Price', False)
    action('setModuleEnabled', module=module, enabled=False)
    final = req('/state')
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(scaffold=final['scaffold'], active=active,
        beforeReload=before, afterReload=after, paused=paused, resumed=resumed, final=state(), screenshots=shots), indent=2))
    action('setModuleEnabled', module='calculator', enabled=calculator_enabled)
    print('PASS: Render registration, drop valuation, world reload, idle restart, manual reset, idle pause with frozen time/rates, paused world reload, resume, pause-off reset, Floyd HUD')


if __name__ == '__main__':
    main()

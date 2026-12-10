"""Verify PR 30's combined HUD tint and blurred panels in the isolated offline client."""
import json
import pathlib
import statistics
import time
from PIL import Image

import runpy

bridge = runpy.run_path(str(pathlib.Path(__file__).resolve().parent.parent / "scripts/verify-esp-ui-runtime.py"))
req, action, setting, wait = (bridge[key] for key in ("req", "action", "setting", "wait"))

ROOT = pathlib.Path(__file__).resolve().parent.parent
CONFIG = ROOT / 'versions/26.1.2/run/config/floydaddons/control-bridge.json'


def main():
    assert pathlib.Path(req('/health')['settings']).resolve() == CONFIG.resolve()
    state = req('/state')
    version = next(s.split('=', 1)[1] for s in (ROOT / 'gradle.properties').read_text().splitlines() if s.startswith('mod_version='))
    assert state['scaffold']['version'] == version
    assert state['scaffold']['minecraftVersion'] == '26.1.2'
    if not state['connected']:
        action('openWorld', world='floyd-mob-esp-test')
        wait(lambda: req('/state')['connected'])
    assert req('/state')['server']['singleplayer']
    for module in ['time changer', 'custom sky', 'player esp', 'mob esp']:
        action('setModuleEnabled', module=module, enabled=False)
    action('setModuleEnabled', module='calculator', enabled=True)
    setting('panel style', 'Per-Panel Style', False)
    setting('panel style', 'Panel Blur', True)
    setting('panel style', 'Panel Blur Strength', 20)
    setting('dark mode', 'Darkness', 60)
    req('/screen', {'screen': 'close'})
    req('/chat', {'message': '/time set 6000'})
    stamp = time.strftime('%Y%m%d-%H%M%S')
    evidence = {'scaffold': state['scaffold'], 'screenshots': []}

    def capture(label):
        time.sleep(.6)
        state = req('/state')
        assert state['connected'] and state['server']['singleplayer']
        path = req('/screenshot', {'fileName': f'dark-mode-pr30-{stamp}-{label}.png'})['path']
        evidence['screenshots'].append({'label': label, 'path': path, 'state': state})
        print(path, flush=True)
        return state

    capture('setup')
    for kernel in [0, 1]:
        setting('panel style', 'Panel Blur Type', kernel)
        frames = []
        for enabled in [False, True]:
            action('setModuleEnabled', module='dark mode', enabled=enabled)
            state = capture(f'blur-{kernel}-dark-{enabled}')
            module = next(m for c in state['modules']['categories'] for m in c['modules'] if m['name'] == 'Dark Mode')
            assert module['enabled'] == enabled, module
            blur = state['render']['panelBlur']
            assert blur['completedDraws'] > 0 and not blur['initializationFailed'] and not blur['drawFailed'], blur
            frames.append(Image.open(evidence['screenshots'][-1]['path']).convert('RGB'))
        ui = state['calculator']['ui']
        x, y, scale = ui['x'], ui['y'], ui['scale']
        ratios = {}
        for label, rect in [('text', (15, 40, 310, 140)), ('backdrop', (30, 65, 260, 95))]:
            box = tuple(round(v) for v in (x + rect[0]*scale, y + rect[1]*scale, x + rect[2]*scale, y + rect[3]*scale))
            pairs = zip(frames[0].crop(box).get_flattened_data(), frames[1].crop(box).get_flattened_data())
            samples = [sum(b)/sum(a) for a, b in pairs if (min(a) > 220 if label == 'text' else sum(a) > 200)]
            assert samples, f'No visible calculator {label} pixels'
            ratio = statistics.median(samples)
            # At 60% darkness both text and sampled backdrop receive the same single tint.
            assert .38 < ratio < .42, (kernel, label, ratio)
            ratios[label] = ratio
        evidence[f'kernel-{kernel}-brightness-ratios'] = ratios
    for screen in ['chat', 'inventory', 'hud']:
        req('/screen', {'screen': screen})
        capture(screen)
    output = ROOT / 'tmp/pr30-runtime.json'
    output.write_text(json.dumps(evidence, indent=2))
    req('/screen', {'screen': 'close'})
    action('setModuleEnabled', module='dark mode', enabled=False)
    action('setModuleEnabled', module='calculator', enabled=False)
    try:
        action('disconnect')
    except TimeoutError:
        # Saving the integrated world can outlast the HTTP request.
        pass
    def disconnected():
        try:
            return not req('/state')['connected']
        except TimeoutError:
            return False
    wait(disconnected)
    evidence['disconnected'] = True
    output.write_text(json.dumps(evidence, indent=2))
    print('PASS: fresh build, offline state, both blur kernels, HUD tint, screen and HUD editor screenshots', flush=True)


if __name__ == '__main__':
    main()

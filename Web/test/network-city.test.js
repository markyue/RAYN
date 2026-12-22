import test from 'node:test';
import assert from 'node:assert/strict';
import { appLocation } from '../src/location.js';
import { mainlandCity } from '../src/china-places.js';
import { defaults, persist, readStored } from '../src/preferences.js';

const city = { country_code: 'cn', prov: '江苏', city: '南京' };
const bridge = (getCurrentPosition, userAgent = 'RAYN-TV') => {
    let count = 0;
    return {
        navigator: { userAgent, geolocation: { getCurrentPosition } },
        setTimeout, clearTimeout,
        get requests() { return count; },
        async fetch(path, options) {
            count++;
            assert.equal(path, '/network-city.json');
            assert.equal(options.credentials, 'omit');
            assert.equal(options.mode, 'same-origin');
            return { ok: true, json: async () => city };
        }
    };
};

test('network suggestions resolve only an exact mainland province and city', () => {
    assert.equal(mainlandCity(city).id, 'cn-320100');
    assert.equal(mainlandCity({ ...city, prov: '江苏省', city: '南京市' }).id, 'cn-320100');
    assert.equal(mainlandCity({ ...city, prov: '北京', city: '北京' }).id, 'beijing');
    for (const invalid of [{ country_code: 'us' }, { prov: '浙江' }, { city: '南' },
        { city: '鼓楼区' }, { city: '' }, { prov: null }, { prov: '香港', city: '香港' }])
        assert.equal(mainlandCity({ ...city, ...invalid }), null);
});

test('IP lookup is off by default and a device timeout cannot silently enable it', async () => {
    assert.equal(defaults.ipCity, false);
    const env = bridge((ok, fail) => fail({ code: 3 }));
    const signal = new AbortController().signal;
    for (const opts of [{}, { networkOnly: true }, { allowIP: 'true' }]) {
        assert.deepEqual(await appLocation(signal, opts, env), { ask: true });
    }
    assert.equal(env.requests, 0);
});

test('TV without a source skips the permission dialog and never chooses a suggestion itself', async () => {
    let attempts = 0;
    const env = bridge(() => attempts++, 'RAYN-TV RAYN-IP-ONLY');
    const result = await appLocation(new AbortController().signal, { allowIP: true }, env);
    assert.equal(attempts, 0);
    assert.equal(result.device, undefined);
    assert.equal(result.suggestion.id, 'cn-320100');
    assert.equal(env.requests, 1);
});

test('a usable device fix makes no IP request, an unavailable fix can suggest a city', async () => {
    const env = bridge((ok) => ok({ coords: { latitude: 12, longitude: 34 } }));
    const signal = new AbortController().signal;
    assert.equal((await appLocation(signal, { allowIP: true }, env)).device.id, 'device');
    assert.equal(env.requests, 0);
    const slow = bridge((ok, fail) => fail({ code: 3 }));
    assert.equal((await appLocation(signal, { allowIP: true }, slow)).suggestion.id, 'cn-320100');
    assert.equal(slow.requests, 1);
});

test('denial requires a separate choice and cancelling an in-flight lookup drops delayed data', async () => {
    const env = bridge((ok, fail) => fail({ code: 1 }));
    const controller = new AbortController();
    assert.deepEqual(await appLocation(controller.signal, { allowIP: true }, env), { ask: true });
    assert.equal(env.requests, 0);
    const result = appLocation(controller.signal, { allowIP: true, networkOnly: true }, env);
    controller.abort();
    assert.deepEqual(await result, {});
    assert.equal(env.requests, 1);
});

test('confirmed city reopens without a star, no IP response is persisted', () => {
    let raw;
    globalThis.localStorage = { getItem: () => raw, setItem: (_, value) => { raw = value; } };
    try {
        const choice = mainlandCity({ ...city, ip: 'not-for-storage' });
        assert.ok(persist(defaults, [], choice, choice));
        assert.equal(readStored().last.id, choice.id);
        assert.equal(readStored().saved.length, 0);
        assert.doesNotMatch(raw, /not-for-storage/);
    } finally {
        delete globalThis.localStorage;
    }
});

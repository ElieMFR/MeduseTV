import assert from 'node:assert/strict';
import fs from 'node:fs';
import { test } from 'node:test';

const assets = new URL('../../app/src/main/assets/native/', import.meta.url);
const source = fs.readFileSync(new URL('ServerMessagePlugin.js', assets), 'utf8').replace('export class', 'return class');

function load() {
    const shown = [];
    const handlers = [];
    const window = { NativePlayer: { showMessage: (...args) => shown.push(args) } };
    const client = () => ({ subscribe: (types, handler) => { assert.deepEqual(types, ['GeneralCommand']); handlers.push(handler); } });
    let created;
    const Plugin = new Function('window', source)(window);
    new Plugin({ ServerConnections: { getApiClients: () => [client()] }, events: { on: (_, name, fn) => { if (name === 'apiclientcreated') created = fn; } } });
    return { shown, handlers, connect: () => created({}, client()) };
}

test('un message du serveur est transmis au lecteur interne', () => {
    const { shown, handlers } = load();
    handlers[0]({ Data: { Name: 'DisplayMessage', Arguments: { Header: 'Direct', Text: 'Nouvelle tentative…', TimeoutMs: '5000' } } });
    handlers[0]({ Data: { Name: 'MoveUp' } });
    assert.deepEqual(shown, [['Direct', 'Nouvelle tentative…', 5000]]);
});

test('une connexion ouverte plus tard est écoutée aussi', () => {
    const { shown, handlers, connect } = load();
    connect();
    handlers[1]({ Data: { Name: 'DisplayMessage', Arguments: { Text: 'Chaîne indisponible' } } });
    assert.deepEqual(shown, [[null, 'Chaîne indisponible', 0]]);
});

test('le lecteur de messages fait partie des modules chargés', () => {
    assert.match(fs.readFileSync(new URL('nativeshell.js', assets), 'utf8'), /'ServerMessagePlugin'/);
});

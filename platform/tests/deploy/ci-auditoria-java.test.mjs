// Auditoria Java do CI: uma falha passageira do osv-scanner (Maven Central com 429) é repetida, mas
// erro que persiste e vulnerabilidade crítica nova continuam derrubando o job. Roda o passo real do
// ci.yml, com `docker` e `sleep` falsos na frente do PATH.
import assert from 'node:assert/strict';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { test } from 'node:test';
import { bash, pastaTemp, platform } from './_apoio.mjs';

const ci = readFileSync(join(platform, '../.github/workflows/ci.yml'), 'utf8').replace(/\r\n/g, '\n');
const passo = ci.slice(ci.indexOf('- name: OSV-Scanner no pom.xml'));
const script = passo.slice(passo.indexOf('run: |\n') + 'run: |\n'.length)
  .split('\n').map((linha) => linha.replace(/^ {10}/, '')).join('\n');
const aceitas = passo.match(/CRITICAS_ACEITAS: '(.+)'/)[1];

const LIMPO = { results: [] };
const comCritica = (id) => ({
  results: [{ packages: [{
    package: { name: 'org.exemplo:lib', version: '1.0' },
    vulnerabilities: [{ id, database_specific: { severity: 'CRITICAL' } }],
    groups: [{ ids: [id], max_severity: '9.8' }],
  }] }],
});

/** Roda o passo; o scanner falso devolve um código por tentativa (o último se repete). */
function auditar(codigos, relatorio = LIMPO) {
  const dir = pastaTemp();
  const falso = (nome, corpo) => writeFileSync(join(dir.node, nome), `#!/usr/bin/env bash\n${corpo}\n`, { mode: 0o755 });
  writeFileSync(join(dir.node, 'relatorio.json'), JSON.stringify(relatorio));
  falso('docker', `
    echo x >> "${dir.bash}/tentativas"
    codigos=(${codigos.join(' ')})
    n=$(wc -l < "${dir.bash}/tentativas")
    rc=\${codigos[n-1]:-\${codigos[-1]}}
    if [ "$rc" -ge 2 ]; then echo 'lixo de uma tentativa que falhou'; else cat "${dir.bash}/relatorio.json"; fi
    exit "$rc"`);
  falso('sleep', `echo "$1" >> "${dir.bash}/esperas"`);
  writeFileSync(join(dir.node, 'passo.sh'), script);

  // Como o Actions roda: bash -e, no diretório de trabalho (aqui, a pasta temporária).
  const r = bash(['-c', `cd "${dir.bash}" && PATH="${dir.bash}:$PATH" bash -e passo.sh`], { env: { CRITICAS_ACEITAS: aceitas } });
  const linhas = (nome) => (existsSync(join(dir.node, nome)) ? readFileSync(join(dir.node, nome), 'utf8').trim().split('\n') : []);
  return { ...r, tentativas: linhas('tentativas').length, esperas: linhas('esperas').map(Number) };
}

test('sem falha, o scanner roda uma vez só e não espera', () => {
  const r = auditar([0]);
  assert.equal(r.code, 0, r.err);
  assert.equal(r.tentativas, 1);
  assert.deepEqual(r.esperas, []);
});

test('falha passageira do scanner é repetida, com espera, e o job passa', () => {
  const r = auditar([127, 127, 0]);
  assert.equal(r.code, 0, r.out + r.err);
  assert.equal(r.tentativas, 3);
  assert.equal(r.esperas.length, 2);
  assert.match(r.out, /Nenhuma vulnerabilidade crítica/);
});

test('falha que persiste derruba o job com o código do scanner', () => {
  const r = auditar([127]);
  assert.equal(r.code, 127);
  assert.equal(r.tentativas, 4);
  assert.match(r.out, /::error::osv-scanner falhou/);
  assert.doesNotMatch(r.out, /Nenhuma vulnerabilidade crítica/);
});

test('as esperas somam mais de um minuto (o 429 de 23/12 durou isso) e cabem no prazo do job', () => {
  const total = auditar([127]).esperas.reduce((a, b) => a + b, 0);
  assert.ok(total > 60 && total <= 300, `esperas somam ${total}s`);
});

test('código 1 (achou vulnerabilidades) é resultado, não falha: não repete', () => {
  const r = auditar([1], comCritica(JSON.parse(aceitas)[0]));
  assert.equal(r.code, 0, r.out + r.err);
  assert.equal(r.tentativas, 1);
});

test('crítica nova derruba o job, inclusive quando aparece depois de uma falha passageira', () => {
  for (const codigos of [[1], [127, 1]]) {
    const r = auditar(codigos, comCritica('GHSA-nova-nova-nova'));
    assert.equal(r.code, 1, r.out + r.err);
    assert.equal(r.tentativas, codigos.length);
    assert.match(r.out, /org\.exemplo:lib@1\.0 GHSA-nova-nova-nova/);
  }
});

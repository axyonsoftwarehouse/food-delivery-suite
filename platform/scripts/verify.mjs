import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const defaultJavaHome = process.env.JAVA_HOME ?? (existsSync('C:\\Users\\werne\\tools\\jdk-21') ? 'C:\\Users\\werne\\tools\\jdk-21' : undefined);
const integration = process.env.VERIFY_INTEGRATION === '1';
// No PC o Maven roda offline (-o), apoiado no cache local .m2-cache, que não é
// versionado. Num runner limpo esse cache nasce vazio, então o CI liga
// VERIFY_ONLINE=1 e o Maven baixa o que precisa.
const mvnOffline = process.env.VERIFY_ONLINE === '1' ? [] : ['-o'];
let failures = 0;

function run(name, command, args, { cwd = root, env = {} } = {}) {
  process.stdout.write(`\n▶ ${name}\n`);
  const result = spawnSync(command, args, { cwd, stdio: 'inherit', shell: true, env: { ...process.env, ...env } });
  if (result.status !== 0) {
    failures += 1;
    console.error(`\n✖ ${name} falhou (código ${result.status ?? 'desconhecido'})`);
  } else {
    console.log(`✔ ${name}`);
  }
}

function envFile(path) {
  const values = {};
  if (!existsSync(path)) return values;
  for (const line of readFileSync(path, 'utf8').split(/\r?\n/)) {
    const match = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/);
    if (match) values[match[1]] = match[2].replace(/^["']|["']$/g, '');
  }
  return values;
}

async function waitForReady(url, attempts = 60, timeoutMs = 5000) {
  // Sem prazo por tentativa, o fetch pendura para sempre quando a porta está
  // publicada mas o app ainda não responde (o caso do Docker durante a subida).
  // Cada tentativa agora tem prazo próprio, e a espera tem limite de tentativas.
  for (let attempt = 1; attempt <= attempts; attempt++) {
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(timeoutMs) });
      if (response.ok) return true;
    } catch { /* ainda subindo, sem resposta, ou estourou o prazo da tentativa */ }
    await new Promise((resolve) => setTimeout(resolve, 2000));
  }
  return false;
}

// --- Verificação sempre executada (sem banco) ---
run('Testes Java (api-java)', 'mvn', [...mvnOffline, '-q', '-Dmaven.repo.local=.m2-cache', 'test'], { cwd: join(root, 'apps/api-java'), env: { JAVA_HOME: defaultJavaHome } });
// O tsconfig do site tem "incremental": true, e um tsconfig.tsbuildinfo velho
// já deixou passar um erro de tipo real (código 0). Aqui a checagem roda sem
// cache, como num checkout limpo do CI.
run('Tipos do site (tsc)', 'npx', ['tsc', '--noEmit', '--incremental', 'false'], { cwd: join(root, 'apps/web') });
run('Testes do site (node --test)', 'node', ['--test', 'app/online-payment.test.ts', 'app/cash.test.ts', 'app/quantity.test.ts', 'app/subscription-format.test.ts', 'app/coupon-format.test.ts', 'app/date-only.test.ts', 'app/loja/order-status.test.ts', 'app/loja/eta.test.ts', 'app/loja/offline-cache.test.ts', 'app/loja/guest-cart.test.ts', 'app/loja/delivery-status.test.ts', 'app/return-path.test.ts', 'app/painel/finish-order.test.ts', 'app/painel/store-access.test.ts', 'app/painel/admin-access.test.ts', 'app/poll-plan.test.ts','app/empty-when-forbidden.test.ts','app/para-restaurantes/offer.test.ts', 'sentry.shared.test.ts'], { cwd: join(root, 'apps/web') });
run('Build do site (next build)', 'npm', ['run', 'build'], { cwd: join(root, 'apps/web') });
run('Tipos do app da cozinha (tsc)', 'pnpm', ['--filter', '@foodie/kitchen', 'typecheck'], { cwd: root });
run('Testes do app da cozinha (jest)', 'pnpm', ['--filter', '@foodie/kitchen', 'test'], { cwd: root });
run('Tipos do cliente de API (tsc)', 'pnpm', ['--filter', '@foodie/api-client', 'typecheck'], { cwd: root });
run('Dockerfiles (COPY aponta para arquivo existente)', 'node', ['scripts/check-dockerfiles.mjs'], { cwd: root });
run('Compose (variáveis da API declaradas)', 'node', ['scripts/check-compose-env.mjs'], { cwd: root });
run('Scripts de deploy (node --test)', 'node', ['--test', 'tests/deploy/*.test.mjs'], { cwd: root });
run('Testes das ferramentas (tsx --test)', 'pnpm', ['--filter', '@foodie/tools', 'test'], { cwd: root });

// --- Verificação integrada com banco efêmero (opt-in) ---
if (integration) {
  // Variáveis explícitas permitem rodar com credenciais efêmeras sem abrir arquivos locais.
  const platformEnv = process.env.DB_PASSWORD && process.env.DB_ROOT_PASSWORD && process.env.DEMO_PASSWORD
    ? {} : envFile(join(root, '.env'));
  const toolsEnv = process.env.DEMO_PASSWORD ? {} : envFile(join(root, 'tools/.env'));
  const dbPassword = process.env.DB_PASSWORD ?? platformEnv.DB_PASSWORD;
  const dbRootPassword = process.env.DB_ROOT_PASSWORD ?? platformEnv.DB_ROOT_PASSWORD;
  const demoPassword = process.env.DEMO_PASSWORD ?? toolsEnv.DEMO_PASSWORD ?? platformEnv.DEMO_PASSWORD;
  if (!dbPassword || !dbRootPassword || !demoPassword) {
    console.error('\n✖ VERIFY_INTEGRATION=1 exige DB_PASSWORD, DB_ROOT_PASSWORD e DEMO_PASSWORD no ambiente ou nos arquivos locais de configuração');
    process.exit(1);
  }
  const composeEnv = { ...process.env, DB_PASSWORD: dbPassword, DB_ROOT_PASSWORD: dbRootPassword };
  const base = 'http://127.0.0.1:4101';

  // Uma execução anterior morreu dentro da espera e deixou os contêineres de teste
  // de pé, sem limpeza. O handler de saída é síncrono (spawnSync) e roda em
  // qualquer saída, inclusive a anormal.
  let testeNoAr = false;
  const derrubarTeste = () => spawnSync('docker', ['compose', '-f', 'docker-compose.test.yml', 'down', '-v'],
    { cwd: root, stdio: 'ignore', shell: true, env: composeEnv });
  process.on('exit', (codigo) => {
    if (!testeNoAr) return;
    process.stderr.write(`\n(verificação saiu com ${codigo} — derrubando os contêineres de teste)\n`);
    derrubarTeste();
  });

  try {
    run('Subindo banco/API de teste efêmeros', 'docker', ['compose', '-f', 'docker-compose.test.yml', 'up', '-d', '--build'], { env: composeEnv });
    testeNoAr = true;
    if (!(await waitForReady(`${base}/ready`))) {
      failures += 1;
      console.error('\n✖ API de teste não ficou pronta — últimas linhas do contêiner:');
      spawnSync('docker', ['logs', '--tail', '30', 'foodie-test-test-api-1'],
        { cwd: root, stdio: 'inherit', shell: true, env: composeEnv });
    } else {
      // Implantação inicial da produção: roda antes do seed (banco limpo) e duas vezes (não pode duplicar).
      const implantacaoEnv = { DB_HOST: '127.0.0.1', DB_PORT: '3308', DB_USER: 'foodie', DB_PASSWORD: dbPassword, DB_NAME: 'foodie_platform',
        ADMIN_NAME: 'Administrador Verificação', ADMIN_EMAIL: 'admin@verificacao.test', ADMIN_PASSWORD: demoPassword,
        PLANOS_JSON: '[{"nome":"Verificação","precoCentavos":1000,"dias":30}]' };
      run('Implantação inicial (1ª vez)', 'pnpm', ['--filter', '@foodie/tools', 'implantacao:inicial'], { env: implantacaoEnv });
      run('Implantação inicial (2ª vez, sem duplicar)', 'pnpm', ['--filter', '@foodie/tools', 'implantacao:inicial'], { env: implantacaoEnv });
      run('Seed demonstrativo no banco de teste', 'pnpm', ['--filter', '@foodie/tools', 'seed'], {
        env: { DB_HOST: '127.0.0.1', DB_PORT: '3308', DB_USER: 'foodie', DB_PASSWORD: dbPassword, DB_NAME: 'foodie_platform', DEMO_PASSWORD: demoPassword },
      });
      run('Regressões no MariaDB (concorrência, equipe, chat, exclusão de conta, índice dos pedidos, loja expirada, dia dos relatórios, dia local e estorno)', 'mvn',
        [...mvnOffline, '-q', '-Dmaven.repo.local=.m2-cache', '-Dtest=SecurityDatabaseIntegrationTest,PrivacyDatabaseIntegrationTest,OrderListIndexIntegrationTest,RestaurantVisibilityIntegrationTest,ReportDayIntegrationTest,LocalDayIntegrationTest,RefundedRevenueIntegrationTest', 'test'], {
          cwd: join(root, 'apps/api-java'),
          env: { JAVA_HOME: defaultJavaHome, FOODIE_INTEGRATION_DB: '1', DB_PASSWORD: dbPassword },
        });
      const smokeEnv = { API_PORT: '4101', API_INTERNAL_URL: base, DEMO_PASSWORD: demoPassword };
      run('Smoke: fluxo completo', 'pnpm', ['--filter', '@foodie/tools', 'smoke'], { env: smokeEnv });
      run('Smoke: carrinho', 'pnpm', ['smoke:cart'], { env: smokeEnv });
      run('Smoke: catálogo (contrato da lista)', 'pnpm', ['smoke:catalog'], { env: smokeEnv });
      run('Smoke: importação de catálogo', 'pnpm', ['smoke:import'], { env: smokeEnv });
      run('Smoke: exceções', 'pnpm', ['smoke:exceptions'], { env: smokeEnv });
      run('Smoke: contas', 'pnpm', ['smoke:auth'], { env: smokeEnv });
      run('Smoke: cobertura por CEP', 'pnpm', ['smoke:coverage'], { env: smokeEnv });
      run('Smoke: assinatura (contrato da tela)', 'pnpm', ['smoke:subscription'], { env: smokeEnv });
      run('Smoke: implantação inicial (login do administrador)', 'pnpm', ['smoke:implantacao'], {
        env: { ...smokeEnv, ADMIN_EMAIL: 'admin@verificacao.test', ADMIN_PASSWORD: demoPassword },
      });
    }
  } finally {
    run('Derrubando banco de teste efêmero', 'docker', ['compose', '-f', 'docker-compose.test.yml', 'down', '-v'], { env: composeEnv });
    testeNoAr = false;
  }
}

if (failures > 0) {
  console.error(`\n${failures} verificação(ões) falharam.`);
  process.exit(1);
}
console.log('\nTodas as verificações passaram.');

# Runbook da VPS — Foodie

Documento operacional. Última atualização: **03/11/2026** — verificado por SSH na VPS.
Público: quem opera a VPS (hoje, Werner).
Objetivo: permitir subir, atualizar, diagnosticar e recuperar a plataforma
na VPS **sem depender de IA** para cada passo.

> A VPS usa **UTC**. Se um horário deste documento não bater com o seu relógio,
> some 3 horas (Brasília = UTC−3).

> **Convenção.** Todo fato abaixo foi lido da própria VPS em 30/09/2026, exceto
> o que estiver marcado como **`(a confirmar)`**. Não preencher lacuna por dedução.

## 0. Estado verificado da VPS (03/11/2026)

| Item | Valor |
| --- | --- |
| Código implantado | **`f4dd4c8`** (PR #97) — deploy pelo botão do GitHub em 03/11/2026 21:10 UTC |
| Schema (`/ready`) | **`077`** |
| `main` remoto | `f4dd4c8` — **VPS e `origin/main` alinhados** |
| Registro de deploy | `/home/deploy/foodie-platform/.deployed` (sha, sha256, schema, data, release anterior) |
| Web público | `https://staging.2.29.42.104.sslip.io` → HTTP 200 |
| API | `https://api.staging.2.29.42.104.sslip.io/ready` → `{"status":"ready","schemaVersion":"077"}` |
| Contêineres | api `healthy`, db `healthy`, web `Up` |
| Disco | `25G` de `38G` (**69%**), `12G` livres |
| Firewall | `ufw` ativo: apenas 22, 80, 443 |
| SSH root | **desabilitado** (`PermitRootLogin no`, `PasswordAuthentication no`) |

> **A VPS está alinhada com o `origin/main`.** Publicar agora é um comando só, no seu
> PC: `.\platform\deploy\release.ps1` (seção 4).
>
> **Como conferir o que está no ar:** `cat /home/deploy/foodie-platform/.deployed`.
> Para uma verificação independente (sem confiar no registro), compare o hash de
> blob de um arquivo — foi assim que identificamos que a VPS rodava `bf8a6a3`:
>
> ```bash
> f=/home/deploy/foodie-platform/apps/web/app/painel/layout.tsx
> { printf 'blob %s\0' "$(stat -c%s "$f")"; cat "$f"; } | sha1sum
> # compare com: git rev-parse HEAD:platform/apps/web/app/painel/layout.tsx
> ```

## 1. Informações da VPS

| Item | Valor |
| --- | --- |
| Provedor | Hetzner (KVM) — `sys_vendor=Hetzner` |
| Instance ID | `165969506` |
| Nome do host | `production-01` |
| Região / zona | `eu-central` / `hel1-dc2` — o console da Hetzner rotula **"Helsinki DC Park 1"** |
| IPv4 | `2.29.42.104` |
| IPv6 | `2a01:4f9:c013:5baf::1/64` |
| Sistema | Ubuntu 24.04, kernel `6.8.0-138-generic` |
| Docker / Compose | `29.1.3` / `2.40.3` |
| Plano | **`(a confirmar)`** — recursos (4 GB / 40 GB) compatíveis com CX23; leia o plano no console da Hetzner |
| Usuário de operação | `deploy` (com `sudo` sem senha) |
| Chave SSH (no seu PC) | `C:\Users\werne\.ssh\foodie_vps` |
| **Pasta da plataforma** | `/home/deploy/foodie-platform` (= o conteúdo de `platform/` do repositório) |
| **Pasta de deploy** | `/home/deploy/foodie-platform/deploy` |
| Pasta de monitoramento | `/home/deploy/foodie-platform/monitoring` |
| Releases preparados | `/home/deploy/releases/<commit>/` |
| Projeto Compose (staging) | `foodie-staging` |
| Domínio (web) | `staging.2.29.42.104.sslip.io` |
| API | `api.staging.2.29.42.104.sslip.io` |
| Portas 80/443 | ocupadas pelo **`edge-caddy-1`**, um Caddy compartilhado com os outros projetos da VPS (conferido em 07/11/2026). O Caddy do `foodie-staging` está **parado**; ver §9 |

> **Atenção ao caminho.** Não existe `/home/deploy/foodie-platform/platform/`.
> O que foi implantado na VPS é o **conteúdo da pasta `platform/`** do
> repositório, então o deploy fica em `.../foodie-platform/deploy`. Isso importa
> para todo comando deste runbook.

O domínio `sslip.io` é **temporário de homologação**.

## 2. Como logar na VPS

**No seu PC (PowerShell), não na VPS.**

```powershell
ssh -i "$env:USERPROFILE\.ssh\foodie_vps" deploy@2.29.42.104
```

Depois de logado, o prompt muda para algo como `deploy@production-01:~$`.

Se der `Permission denied`:

- A chave existe? `Test-Path "$env:USERPROFILE\.ssh\foodie_vps"`
- O Windows às vezes bloqueia a permissão do arquivo — ajuste com `icacls`.

**Nunca logue como root** — e você não conseguiria: o SSH do root está
desabilitado (seção 11). Use `deploy` e, quando precisar, `sudo <comando>`
(o `sudo` do `deploy` é sem senha).

## 3. Verificar a saúde da plataforma

```bash
curl -fsS https://api.staging.2.29.42.104.sslip.io/ready
# {"status":"ready","schemaVersion":"053"}
```

Ou, dentro da VPS, direto no contêiner:

```bash
cd /home/deploy/foodie-platform/deploy
docker compose exec -T api curl -fsS http://localhost:4001/ready
```

Para saber **qual código está no ar** (gravado pelo `deploy.sh` a cada release):

```bash
cat /home/deploy/foodie-platform/.deployed
```

**Como saber se o `schemaVersion` está certo** — não decore o número. Ele é a
última migration aplicada (lida de `flyway_schema_history`) e deve bater com a
**maior** `V0xx__*.sql` presente em
`/home/deploy/foodie-platform/apps/api-java/src/main/resources/db/migration`.
Referência:

| Commit | Maior migration | `schemaVersion` |
| --- | --- | --- |
| `cf8493a` | `V074__session_idle_timeout.sql` | `074` |
| `a5d4d7e` | `V076__estimated_time.sql` | `076` |
| `f4dd4c8` (**na VPS hoje**) | `V077__subscription_next_charge_backfill.sql` | `077` |

**Duas coisas que parecem erro e não são:**

- `foodie-staging-migrate-1` aparece como **`Exited (0)`** — é um contêiner de
  execução única (`restart: "no"`). Saiu com sucesso; o `docker ps` normal nem
  o mostra. Só é problema se o código de saída não for `0`.
- `migrate` com `health=unhealthy` no `docker inspect` — contêiner parado não
  tem healthcheck válido.

## 4. Atualizar a plataforma

> **Dois ambientes (staging e produção):** ver a seção 13. Sem indicar o ambiente, tudo abaixo
> publica no staging.

> **O código na VPS não é um clone do Git.** Não há `.git` em lugar nenhum de
> `/home/deploy/foodie-platform`. Atualizar = enviar um pacote novo. Por isso o
> `update.sh` **não** faz `git pull` (ver seção 10).

### Método recomendado — um comando

No seu PC:

```powershell
cd C:\Users\werne\WebstormProjects\food-delivery-suite\platform
.\deploy\release.ps1                 # publica o commit HEAD
.\deploy\release.ps1 -PackageOnly    # só gera o pacote e mostra os hashes
.\deploy\release.ps1 -Sha bf8a6a3    # republica um commit anterior
```

O `release.ps1` empacota o commit (`git archive`), envia e chama o `deploy.sh`
na VPS. O `deploy.sh` então: **faz backup do banco → guarda o código atual →
aplica → reconstrói → espera `/ready` → confere o `schemaVersion` contra as
migrations do pacote → grava `.deployed`** — e **reverte o código sozinho** se
qualquer etapa falhar.

Ele **aborta se houver arquivos versionados modificados e não commitados**,
porque o pacote vem do commit: o que está só na pasta de trabalho não seria
publicado. Confira depois com `cat /home/deploy/foodie-platform/.deployed`.

Os métodos manuais abaixo continuam válidos como plano B.

### Passo 0 — sempre: backup

```bash
cd /home/deploy/foodie-platform/deploy
bash backup.sh
```

### Método A — pacote completo (o que foi usado em 28/09)

No seu PC, na raiz do repositório:

```powershell
# O -c core.autocrlf=false é obrigatório: com autocrlf=true (padrão no Windows)
# o git archive grava CRLF, e os .sh quebram no Linux.
git -c core.autocrlf=false -c core.eol=lf archive --format=tar `
    -o platform-release-$(git rev-parse --short HEAD).tar HEAD:platform
scp -i "$env:USERPROFILE\.ssh\foodie_vps" `
    platform-release-*.tar `
    deploy@2.29.42.104:/home/deploy/
```

> **Use `git archive`, não `tar` da pasta de trabalho.** O `git archive` gera
> exatamente o layout implantado (o conteúdo de `platform/` na raiz do pacote),
> respeita os fins de linha e **deixa de fora** `node_modules`, `.next` e o
> `.env` local. Um `tar` da pasta levaria tudo isso para a VPS — inclusive
> segredos. É por isso que o `.env` da VPS sobreviveu intacto desde 25/09.
>
> ⚠️ **`core.autocrlf=true` (padrão no Windows) quebra este passo.** Com ele, o
> `git archive` grava CRLF nos arquivos de texto, e no Linux
> `set -euo pipefail\r` morre com `invalid option name` — os `.sh` deixam de
> funcionar. Por isso o comando acima força `core.autocrlf=false`. O `deploy.sh`
> confere isso e **recusa pacotes com CRLF** antes de aplicar qualquer coisa.

Na VPS:

```bash
cd /home/deploy/foodie-platform
tar -xf /home/deploy/platform-release-XXXXXXXX.tar   # sobrescreve o código
cd deploy
docker compose up -d --build
docker compose ps
curl -fsS http://localhost:4001/ready
```

> Duas limitações deste método:
>
> 1. **Não é atômico** e não tem rollback automático. Tenha o pacote anterior
>    à mão (é para isso que serve `/home/deploy/releases/`).
> 2. **Ele não remove arquivos apagados no repositório.** Se o release excluiu
>    um arquivo, ele continua na VPS. Compare `git diff --stat` antes e apague
>    à mão, ou use a Opção 2 da seção 10.

### Método B — deploy cirúrgico de arquivos (usado em 29/09)

Foi assim que a VPS recebeu `bf8a6a3`: só os 3 arquivos alterados foram
copiados, guardando os antigos antes.

```bash
# na VPS, antes de copiar
mkdir -p /home/deploy/releases/<sha>/backup /home/deploy/releases/<sha>/incoming
cp <arquivos que serão sobrescritos> /home/deploy/releases/<sha>/backup/
# ... enviar os novos para incoming/ e copiar por cima ...
cd /home/deploy/foodie-platform/deploy
docker compose up -d --build
```

É rápido, mas **não é atômico** e depende de você acertar a lista de arquivos.
Compare com o `git diff --stat` do commit antes de aplicar.

### Método C — git (depois da seção 10)

```bash
cd /home/deploy/foodie-platform
git pull --ff-only
cd platform/deploy
bash update.sh
```

### Depois de qualquer método

```bash
cd /home/deploy/foodie-platform/deploy
docker compose ps
curl -fsS https://api.staging.2.29.42.104.sslip.io/ready
curl -fsS -o /dev/null -w '%{http_code}\n' https://staging.2.29.42.104.sslip.io
```

### Aplicar o `aafb220` que já está na VPS

O pacote está em `/home/deploy/releases/aafb220/platform-release.tar` e é
byte a byte igual ao `platform-release-aafb220.tar` gerado no seu PC
(md5 `d58a3dd2d7bfa93c8e78bab9bc3196d5`).

```bash
cd /home/deploy/foodie-platform/deploy
bash backup.sh                                    # 1. backup do banco
cd /home/deploy/foodie-platform
tar -xf /home/deploy/releases/aafb220/platform-release.tar   # 2. aplicar
cd deploy
docker compose up -d --build                   # 3. reconstruir
docker compose ps && curl -fsS http://localhost:4001/ready   # 4. conferir
```

O `backup-source.tar` na mesma pasta guarda os arquivos que serão
sobrescritos — é o seu rollback manual.

## 5. Backup e restauração

### Backup manual

```bash
cd /home/deploy/foodie-platform/deploy
bash backup.sh
# Gera deploy/backups/foodie_platform-YYYYMMDD-HHMMSS.sql (mariadb-dump)
```

Para gravar em outro diretório: `BACKUP_DIR=/caminho bash backup.sh`.

**Estado atual dos backups (01/10/2026):** os seis dumps da VPS têm cópia no
PC, em `platform/deploy/backups/` do checkout principal (ignorado pelo git), com
md5 idêntico ao da VPS:

| Arquivo | md5 |
| --- | --- |
| `foodie_platform-20260927-224841.sql` | `40bcca68...` |
| `foodie_platform-20260928-181435.sql` | `2af1ae45...` |
| `foodie_platform-20260930-025817.sql` | `207ea697...` |
| `foodie_platform-20260930-034122.sql` | `2eaf2343...` |
| `foodie_platform-20260930-034312.sql` | `a1560786...` |
| `foodie_platform-20261001-185611.sql` | `998ee962...` (deploy do E48) |

**Regra de ouro:** copie o backup para **fora da VPS** depois de cada deploy
(o `deploy.sh` gera um novo a cada publicação). Além do PC, há o backup
diário cifrado no R2 (§5), cujo ensaio de restauração foi feito em 04/11/2026.

```powershell
# No seu PC, na raiz do repositório
scp -i "$env:USERPROFILE\.ssh\foodie_vps" `
    deploy@2.29.42.104:/home/deploy/foodie-platform/deploy/backups/*.sql `
    .\platform\deploy\backups\
```

### Restauração

```bash
cd /home/deploy/foodie-platform/deploy
bash restore.sh backups/foodie_platform-20260928-181435.sql
curl -fsS http://localhost:4001/ready
```

Faça um **ensaio de restauração** em um banco separado antes de precisar dele
de verdade. O último foi em 04/11/2026 (abaixo); repita todo mês.

> **Não use o `restore.sh` para ensaio:** ele restaura **no banco do staging**.
> O ensaio vai num MariaDB descartável, como abaixo.

### Ensaio de restauração — 04/11/2026

**Parte 1, feita (sem a chave privada):**

- **R2:** um conjunto por dia em `foodie-backups/foodie/AAAA/MM/DD/<stamp>/`
  (banco, uploads e configuração cifrados com `age`, mais `SHA256SUMS`). O de
  04/11 06:03 UTC foi baixado na VPS: `sha256sum -c` **OK** nos três arquivos e
  cabeçalho `age-encryption.org/v1` válido. Arquivos apagados depois.
- **Dump:** o mesmo que subiu ao R2 nesse dia (`foodie_platform-20261104-060329.sql`)
  foi restaurado num `mariadb:11.4` isolado (`--network none`, dados em `tmpfs`),
  em **1 s**: 93 tabelas, schema `077`, 15 usuários, 6 lojas, 101 pedidos (último
  #106, o mesmo do staging), 101 pagamentos, 3 assinaturas, nenhum pedido sem loja.
  O container foi removido no fim.

Comando usado (na VPS, em `/home/deploy/foodie-platform/deploy`):

```bash
D=backups/<dump>.sql; PW=$(openssl rand -hex 16)
docker run -d --name ensaio-restauracao --network none --tmpfs /var/lib/mysql:rw,size=1g \
  -e MARIADB_ROOT_PASSWORD=$PW -e MARIADB_DATABASE=foodie_platform mariadb:11.4
until docker exec ensaio-restauracao mariadb -uroot -p$PW -e 'SELECT 1' >/dev/null 2>&1; do sleep 2; done
docker exec -i ensaio-restauracao mariadb -uroot -p$PW foodie_platform < "$D"
docker exec ensaio-restauracao mariadb -uroot -p$PW foodie_platform -e 'SELECT COUNT(*) FROM orders'
docker rm -f ensaio-restauracao
```

**Parte 2, feita pelo dono em 04/11/2026** (só ele tem a chave privada `age`, no
KeePassXC): o `foodie-20261104T060328Z-database.sql.age` do R2 decifrou no PC e
começou com `MariaDB dump`. Para repetir, no PC, com a chave num arquivo temporário:

```powershell
# 1. Na VPS, baixe o conjunto mais recente para /tmp (não precisa de chave):
ssh -i "$env:USERPROFILE\.ssh\foodie_vps" deploy@2.29.42.104 `
  'P=$(rclone --config /home/deploy/backup-r2/foodie-rclone.conf lsf -R --dirs-only foodie-r2:foodie-backups/foodie/ | grep -E "T[0-9]{6}Z/$" | sort | tail -1); rm -rf /tmp/ensaio-r2; rclone --config /home/deploy/backup-r2/foodie-rclone.conf copy "foodie-r2:foodie-backups/foodie/$P" /tmp/ensaio-r2/ && ls /tmp/ensaio-r2'
# 2. Traga para o PC e apague da VPS:
scp -i "$env:USERPROFILE\.ssh\foodie_vps" "deploy@2.29.42.104:/tmp/ensaio-r2/*-database.sql.age" .
ssh -i "$env:USERPROFILE\.ssh\foodie_vps" deploy@2.29.42.104 'rm -rf /tmp/ensaio-r2'
# 3. Decifre e confira o começo do dump (deve aparecer "MariaDB dump"):
age -d -i C:\caminho\foodie-age.key -o ensaio.sql (Get-Item *-database.sql.age).Name
Get-Content ensaio.sql -TotalCount 3
# 4. Apague o .age, o ensaio.sql e o arquivo temporário da chave.
```

Se o passo 3 mostrar `MariaDB dump`, o ensaio está completo (a parte 1 já provou
que esse dump restaura). **O ensaio de 04/11/2026 está completo.** Repetir
**mensalmente** (README do deploy).

## 6. Diagnóstico rápido

```bash
# 1. O que está rodando (e o que já rodou)
docker ps -a

# 2. Visão por projeto Compose
docker compose ls -a

# 3. Algum contêiner unhealthy?
docker ps --filter health=unhealthy

# 4. Logs (últimas 100 linhas)
cd /home/deploy/foodie-platform/deploy
docker compose logs --tail=100 api
docker compose logs --tail=100 web
docker compose logs --tail=100 db
docker compose logs --tail=100 migrate

# 5. Espaço em disco
df -h
sudo du -sh /var/lib/containerd /var/lib/docker /var/log

# 6. Memória
free -h

# 7. Endpoints
curl -fsS https://api.staging.2.29.42.104.sslip.io/ready
curl -fsS -o /dev/null -w '%{http_code}\n' https://staging.2.29.42.104.sslip.io
```

### Pagamentos: webhook recusado e chave do 3DS

**Alerta `FoodieWebhookRejected` no Telegram:** duas ou mais notificações do Mercado Pago recusadas
(401) em 15 minutos. Enquanto durar, pagamento online e estorno feito no painel do provedor **não são
confirmados** pela notificação. Em 21–23/10/2026 isso durou um dia e meio sem ninguém saber (PR #71: o
`ts` vinha em segundos e a janela comparava em milissegundos; corrigido na PR #83). O log diz o motivo:

```bash
cd /home/deploy/foodie-platform/deploy
docker compose logs --since 30m api | grep "Webhook do Mercado Pago recusado"
```

- `MERCADOPAGO_WEBHOOK_SECRET não configurado` → falta o segredo no `deploy/.env`.
- `fora da janela … ts=… dígitos=…` → o `ts` não bate com o relógio (unidade ou relógio da VPS: `timedatectl`).
- `assinatura=… manifesto=…` → segredo trocado (alguém clicou em "Salvar"/"Redefinir" no painel do
  Mercado Pago?) ou o provedor mudou o formato.

**Desligar o 3DS do cartão (emergência, sem deploy).** O padrão é `on_fraud_risk`: o banco pede a
verificação só em compra arriscada, e o chargeback de fraude da compra autenticada passa para a
bandeira. Desligar devolve esse chargeback para a loja; use só se a verificação estiver impedindo vendas.

```bash
cd /home/deploy/foodie-platform/deploy
echo 'MERCADOPAGO_CARD_3DS=never' >> .env      # o deploy não sobrescreve o deploy/.env
docker compose up -d api                        # recria a API com o .env novo (restart não relê o .env)
docker compose logs --since 2m api | grep "3DS do cartão DESLIGADO"
```

Para religar, troque a linha por `MERCADOPAGO_CARD_3DS=on_fraud_risk` (ou apague) e repita o
`docker compose up -d api`. Valor desconhecido mantém o 3DS **ligado** e avisa no log. A chave vale para
o cartão do pedido e da assinatura; o Pix não tem 3DS.

### Assinatura: cobrança desligada e reativação

A cobrança real da assinatura só acontece com `SUBSCRIPTIONS_ALLOW_REAL_CHARGES=true` **e**
`SUBSCRIPTIONS_ACCOUNT_ACCESS_TOKEN` preenchido. As duas variáveis precisam chegar ao container:
desde a correção P0 de 03/11/2026 o `deploy/docker-compose.yml` as repassa (antes não repassava
nenhuma `SUBSCRIPTIONS_*`, e o job ficava mudo no valor padrão). **Estado em 03/11 após o deploy:**
as variáveis já chegam ao container, mas com `SUBSCRIPTIONS_ALLOW_REAL_CHARGES=false` e tokens vazios;
as três assinaturas continuam `expired` e `subscription_charges` está vazia.

```bash
cd /home/deploy/foodie-platform/deploy
docker compose exec -T api sh -c 'env | grep SUBSCRIPTIONS || echo "nenhuma variável SUBSCRIPTIONS_*"'
docker compose logs --since 10m api | grep "Cobrança real da assinatura"
```

Para ligar, preencha no `deploy/.env` (sem colar segredo no terminal compartilhado):

```dotenv
SUBSCRIPTIONS_ALLOW_REAL_CHARGES=true
SUBSCRIPTIONS_ACCOUNT_ACCESS_TOKEN=...
SUBSCRIPTIONS_ACCOUNT_PUBLIC_KEY=...
```

E recrie só a API (o `restart` não relê o `.env`):

```bash
docker compose up -d api
docker compose logs --since 2m api | grep "Cobrança real da assinatura"
```

Assinatura **expirada** ou **cancelada** bloqueia a loja e não volta sozinha: a loja vê “fale com o suporte”. O admin reativa em
**Painel → Promoções → Assinaturas → Reativar**. Na mesma tela, **Cancelar** tira a loja do ar na hora, com confirmação;
as duas ações ficam na trilha do administrador. A reativação limpa `delinquent_since`, agenda
`next_charge_at = NOW()` e a próxima rodada do job (até 6 h) gera a cobrança Pix. Para conferir:

```bash
cd /home/deploy/foodie-platform/deploy
docker compose exec -T db sh -c 'mariadb -u"$MARIADB_USER" -p"$MARIADB_PASSWORD" "$MARIADB_DATABASE" -e "SELECT id, restaurant_id, status, ends_at, next_charge_at, delinquent_since FROM restaurant_subscriptions ORDER BY id; SELECT COUNT(*) AS charges FROM subscription_charges;"'
```

### E-mail real (SMTP)

O código já tem `SmtpMailService`; até 03/11/2026 o Compose não repassava `MAIL_*` nem
`SPRING_MAIL_*`, então só o provedor `log` era possível. Para produção, preencha no `deploy/.env`:

```dotenv
MAIL_PROVIDER=smtp
MAIL_FROM=no-reply@seudominio.com
SPRING_MAIL_HOST=smtp.seudominio.com
SPRING_MAIL_PORT=587
SPRING_MAIL_USERNAME=...
SPRING_MAIL_PASSWORD=...
SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true
SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true
```

Recrie a API (`docker compose up -d api`) e teste “Esqueci minha senha” com um e-mail real.
Sem `MAIL_PROVIDER=smtp`, o link continua saindo só no log.

### Espaço em disco

**Situação em 30/09/2026:** a limpeza levou o disco de **29 GB (79%)** para
**16 GB (43%)** — 13 GB recuperados, 21 GB livres. O que rendeu:

| Ação | Ganho |
| --- | --- |
| `docker builder prune -f` (cache de build) | ~11,8 GB |
| Imagens de staging com o nome antigo do projeto | ~2,4 GB |
| Imagens do scaffold `production` (`postgres`, `redis`, `pgbouncer`) | ~0,5 GB |
| Imagem `foodie-staging-web:pre-bf8a6a3` + dangling | ~1 GB |

**O que sobrou é intencional:** as imagens `:pre-e226cb2` (rollback do último
deploy, 2,6 GB) e as bases em uso (`mariadb`, `node`, `prom/*`). Não há mais
nada grande e descartável. **Cada deploy novo volta a custar ~2–3 GB.**

**Atualização (07/10/2026):** o disco voltou a **84%** (30 GB de 38 GB) depois
dos ~15 deploys de 05–06/10, e a limpeza levou a **25%** (8,8 GB usados, 27 GB
livres) — 16,9 GB de cache de build, as tags `pre-*` de 15 releases antigas e
as camadas soltas. Para não fazer isso na mão, use o script (roda na VPS):

```bash
bash /home/deploy/foodie-platform/deploy/limpar-disco.sh --ensaio   # mostra o que faria
bash /home/deploy/foodie-platform/deploy/limpar-disco.sh            # limpa
```

Ele guarda as tags `pre-*` dos **dois** releases mais recentes (o atual e o
anterior) e remove o resto, as camadas sem tag e o cache de build. O `deploy.sh`
**recusa publicar** com menos de 8 GB livres (`FOODIE_MIN_FREE_GB`) e roda a
limpeza sozinho quando o disco passa de 70% (`FOODIE_LIMPEZA_EM`) — foi assim
que este problema voltou sem ninguém notar.

O equivalente na mão, se precisar:

```bash
# 1. ver o que dá para recuperar
docker system df

# 2. cache de build (nunca é usado em runtime) — o maior ganho
docker builder prune -f

# 3. imagens de rollback antigas: mantenha SÓ a última (a do deploy atual)
docker images --format '{{.Repository}}:{{.Tag}}' | grep ':pre-' | sort
docker image rm foodie-staging-web:pre-<sha-antigo>

# 4. confirme que a imagem não é usada por nenhum contêiner antes de remover
docker ps -a --format '{{.Image}}' | sort -u
```

> ⚠️ **Nunca rode `docker system prune -a` nem nada com `--volumes` aqui.** O
> legado já foi retirado em 25/09 e o scaffold em 30/09 (seção 8): não há mais
> resíduo de outros projetos. Os volumes existentes são os do `foodie-staging`
> e do `foodie-monitoring`, e todos contêm dados em uso.

> **Não existe legado na VPS para remover.** O pacote legado foi retirado em
> 25/09/2026 (`down -v` nos contêineres, volumes e rede, mais os diretórios
> `/opt/food-delivery-suite` e `/opt/foodie`) — ver `platform/deploy/README.md`.
> Não há contêiner, volume, rede ou diretório do legado sobrando. Os únicos
> itens fora do projeto atual que existiram — o scaffold `production` e as imagens
> com o nome antigo do projeto — foram removidos em 30/09.

**Sinais de alarme:**

- Disco acima de 90%. **O consumo mora em `/var/lib/containerd`** (22 GB dos
  26 GB usados em 30/09), não em `/var/lib/docker` (2,6 GB). Limpe com
  `docker image prune -a` e `docker builder prune` — confira antes o que sai
  (`docker images`, `docker system df`). Atenção: `docker builder prune
  --dry-run` **não** é aceito pela versão instalada.
- Contêiner `Restarting` em loop → veja os logs dele.
- `/ready` sem resposta → `docker compose logs api` e `migrate`.
- `df -h` em `/` acima de 90% com contêineres saudáveis → quase sempre lixo de
  imagem/build, não dado.

**Baseline (30/09/2026, pós-deploy)** para comparar depois: disco 79%, memória
1,3 Gi em uso de 3,7 Gi, api `healthy`, 0 reinícios.

## 7. O que NÃO fazer

- ❌ `docker compose down -v` sem backup — o `-v` apaga volumes, ou seja, **o banco**.
- ❌ `docker system prune -a` sem conferir o que será removido.
- ❌ Remover qualquer recurso do projeto Compose `production` (ver seção 8).
- ❌ Editar arquivos à mão em `/home/deploy/foodie-platform/` para "testar" — o
  próximo deploy sobrescreve e você perde o rastro.
- ❌ **Assumir que o que está em `/home/deploy/releases/<sha>/` foi aplicado.**
  Em 30/09, `releases/aafb220/` estava lá e a VPS rodava `bf8a6a3`.
- ❌ Rodar como `root` o que pode rodar como `deploy`.
- ❌ Deixar senha em script versionado.
- ❌ Rodar `docker system prune` no meio de um deploy.

## 8. Scaffold `production` — investigado e removido em 30/09/2026

**Não era projeto de terceiros nem tinha dados.** Era um andaime criado pelo
próprio provisionamento do servidor, e foi removido depois de confirmado vazio.

**Quem criou:** `/root/bootstrap-production.sh` (15/09 01:11) — o **mesmo script
que criou o usuário `deploy`, endureceu o SSH (`PermitRootLogin no`,
`AllowUsers deploy`) e configurou o `ufw`**. A última seção dele diz
"Create an isolated application stack. Database and cache have no host ports."
e grava `/opt/production/{.env,compose.yaml}` com `POSTGRES_DB=platform`.

**O que era:** `production-postgres-1` (`postgres:16-alpine`),
`production-redis-1` (`redis:7-alpine`) e `production-pgbouncer-1`, em rede
`internal: true`, sem nenhuma porta publicada no host.

**Evidência de que nunca foi usado** (colhida antes de remover):

- banco `platform` com **0 tabelas** e 7519 kB — o tamanho exato de um banco
  vazio;
- Redis com **0 chaves** (`DBSIZE` = 0);
- **nenhuma conexão** em 5432/6379 e logs parados em 15/09 01:32 — só a subida;
- consumo somado dos três contêineres: **~19 MiB de RAM**.

**O que foi feito, em ordem:**

```bash
# 1. backup do config (o script de provisionamento continua em /root)
sudo tar -czf /home/deploy/production-scaffold-20260930.tar.gz -C /opt production

# 2. derrubar o projeto (contêineres e rede), depois os volumes
cd /opt/production && docker compose down
docker volume rm production_postgres_data production_redis_data

# 3. remover o diretório e as imagens que só ele usava
sudo rm -rf /opt/production
docker image rm postgres:16-alpine redis:7-alpine edoburu/pgbouncer:v1.25.2-p0
```

Resultado: `/opt` ficou só com `containerd`, o projeto saiu do
`docker compose ls`, e a remoção rendeu ~0,5 GB (o grosso dos 13 GB veio do
cache de build — seção 6).

**Se precisar recriar algum dia**, tudo está preservado:

- o script de provisionamento: `/root/bootstrap-production.sh` — contém a seção
  que recria o stack; cópia idêntica versionada em `platform/deploy/vps/` (01/10);
- o config usado: `/home/deploy/production-scaffold-20260930.tar.gz` (697 bytes,
  inclui o `.env` — **trate como segredo**).

> ⚠️ **Uma versão anterior deste runbook mandava `docker rm`, `docker volume rm`
> e `sudo rm -rf /opt/production /opt/containers` "porque era legado".** Estava
> errada: o projeto não era legado, e o comando era destrutivo e sem
> verificação. A remoção de 30/09 só aconteceu **depois** de comprovar que o
> banco estava vazio — a ordem acima (conferir → copiar o config → derrubar →
> remover) é o procedimento correto para qualquer projeto desconhecido.

### Como identificar um projeto Compose desconhecido

```bash
docker compose ls -a
docker inspect <container> \
  --format '{{.Name}} | projeto={{index .Config.Labels "com.docker.compose.project"}} | dir={{index .Config.Labels "com.docker.compose.project.working_dir"}}'
```

O rótulo `working_dir` diz de qual pasta o stack subiu — e o nome da pasta
costuma dizer de quem é.

## 9. Perfil público (Caddy)

> **Atualizado em 07/11/2026.** Quem ocupa as portas 80/443 hoje é o **`edge-caddy-1`**
> (`docker ps`: `0.0.0.0:80->80`, `0.0.0.0:443->443`), um Caddy compartilhado com os outros
> projetos da VPS (Story Verse, Umami). O Caddy do perfil `public` do `foodie-staging` está
> **parado** (`docker compose --profile public ps caddy` vazio). A configuração do edge fica **fora
> deste repositório**, em `/home/deploy/edge/Caddyfile` (Compose em `/home/deploy/edge`, projeto
> `edge`). **Não ative o perfil `public`** enquanto o edge estiver de pé: os dois disputariam a
> porta 443.
>
> **Corrigido em 07/11/2026:** os subdomínios de papel estavam escritos sem o `staging.`
> (`cliente.2.29.42.104.sslip.io` em vez de `cliente.staging.2.29.42.104.sslip.io`), então o Caddy
> nunca pediu certificado para os nomes que o Foodie usa (TLS "internal error"). Backup em
> `Caddyfile.bak-20261107-subdominios`. Depois do `caddy reload`, os quatro responderam 200, e o
> Story Verse, o QA e o Umami continuaram no ar.
>
> **Mudado em 11/11/2026:** no bloco do staging, `/backend/*` vai **direto para a API**
> (`handle_path` → `foodie-staging-api-1:4001`), sem passar pelo Next, e `/backend/actuator*`,
> `/backend/v3/api-docs*` e `/backend/swagger-ui*` devolvem 404 (antes respondiam 200 por fora,
> repassados pelo Next). Motivo: nível 2 do teste de carga (`RESULTADO_TESTE_CARGA_2026-11-11.md`).
> Backup em `Caddyfile.bak-2026-11-11-backend-direto`. O `deploy/Caddyfile` da produção tem a mesma
> regra (snippet `foodie_site`).
>
> **Como mudar o Caddyfile do edge sem derrubar os outros projetos:**
> 1. `cp -p Caddyfile Caddyfile.bak-<data>-<motivo>`;
> 2. gerar o arquivo novo num temporário e validar dentro do contêiner:
>    `docker cp <tmp> edge-caddy-1:/tmp/validar && docker exec edge-caddy-1 caddy validate --config /tmp/validar --adapter caddyfile`;
> 3. gravar **por cima**, mantendo o inode (o arquivo é montado direto no contêiner):
>    `cat <tmp> > Caddyfile`. Não use `sed -i` nem `mv`, que trocam o inode, e o contêiner continuaria
>    lendo o arquivo antigo;
> 4. `docker exec edge-caddy-1 caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile`.
>    É um reload sem queda, não um restart.

Histórico: de 25/09/2026 até data `(a confirmar)`, o Caddy do `foodie-staging` ocupava as portas
80/443 (`docker-proxy`). O legado não disputa mais as portas.

Desativar:

```bash
cd /home/deploy/foodie-platform/deploy
docker compose --profile public down
```

Reativar:

```bash
docker compose --profile public up -d
```

**Antes de ativar, confira quem já ocupa 80/443:**

```bash
sudo ss -lntp | grep -E ':80|:443'
```

> **Se você mudar o `Caddyfile`, recrie o contêiner:**
> `docker compose --profile public up -d --force-recreate caddy`.
> O `Caddyfile` é montado como **bind de arquivo**; o `rsync` do deploy troca
> arquivos por *rename*, e um bind de arquivo pode continuar apontando para o
> inode antigo depois da troca. O `up -d --build` não detecta mudança de
> conteúdo no `Caddyfile` (ele não faz parte da config do serviço), então a
> recriação explícita é a forma segura.

Se aparecer outro proxy, **não** ative o perfil `public`: publique a rota no
proxy existente e conecte-o à rede `foodie-staging_default`
(`platform/deploy/README.md`).

## 10. Migrar o deploy para git (recomendado)

**Situação:** `/home/deploy/foodie-platform` é uma **cópia** — não existe `.git`
nem na raiz nem em `deploy/`. O deploy já é automatizado e verificável pelo
`release.ps1` + `deploy.sh` (seção 4), com rollback de código e registro em
`.deployed`. O que o clone ainda acrescenta é ter o **histórico do código** na
VPS (`git log`, `git diff`, `git blame`) em vez de pacotes soltos.

**Detalhe que engana:** `update.sh` testa `[ -d ../.git ]`, que a partir de
`deploy/` significa `/home/deploy/foodie-platform/.git` — ausente hoje. Por
isso o script sempre cai no aviso "sem repositório git em platform/" e apenas
reconstrói o que já está lá.

### Opção 1 — clonar o repositório (layout passa a ter `platform/`)

```bash
cd /home/deploy
mv foodie-platform foodie-platform.bak
git clone https://github.com/axyonsoftwarehouse/food-delivery-suite foodie-platform
cd foodie-platform/platform/deploy
cp /home/deploy/foodie-platform.bak/deploy/.env .env   # o .env não vai no git
cp -r /home/deploy/foodie-platform.bak/deploy/backups ./backups
docker compose up -d --build
```

Dois pontos que tornam isso seguro e que você deve conferir:

1. O nome do projeto Compose vem de `COMPOSE_PROJECT_NAME` no `deploy/.env` (desde
   16/11/2026 o `docker-compose.yml` não fixa mais `name:`; ver a seção 13). É ele
   que faz volumes e contêineres serem reaproveitados mesmo mudando a pasta. Antes
   do `docker compose up`, confira no `.env` copiado — tem de dar `1`:
   `grep -c '^COMPOSE_PROJECT_NAME=foodie-staging$' .env`. Sem isso, você ganharia
   um banco novo e vazio.
2. O stack de monitoramento tem o mesmo cuidado? Confira antes de mover:
   `head -3 /home/deploy/foodie-platform/monitoring/docker-compose.yml`

Depois, ajuste o `update.sh` para apontar um nível acima:

```bash
if [ -d ../../.git ]; then
  git -C ../.. pull --ff-only
else
  echo "sem repositório git; envie o código manualmente"
fi
```

A partir daí, atualizar é:

```bash
cd /home/deploy/foodie-platform
git pull --ff-only
cd platform/deploy
bash update.sh
```

### Opção 2 — manter o layout atual e versionar o script

Clonar o repositório em outro lugar (ex.: `/home/deploy/foodie-src`), gerar o
pacote com `git archive` a partir de `platform/` e aplicar em
`/home/deploy/foodie-platform` com backup e rollback. **Esse script precisa
entrar no repositório** — hoje o que existe em `/home/deploy/releases/` é um
procedimento ad hoc, sem código versionado que o reproduza.

## 11. Segurança

Verificado em 30/09/2026 — a postura está boa:

| Item | Estado |
| --- | --- |
| `PermitRootLogin` | `no` |
| `PasswordAuthentication` | `no` |
| `PubkeyAuthentication` | `yes` |
| `KbdInteractiveAuthentication` | `no` |
| `ufw` | ativo, apenas `22`, `80`, `443` (v4 e v6) |
| `sudo` do `deploy` | sem senha |

- **Login root por SSH está desabilitado.** O root tem senha definida
  (`passwd -S root` → `P`, alterada em 16/09/2026), usável apenas pelo console
  da Hetzner. Rotacionar é higiene opcional, não urgente:
  `sudo passwd root` (ou `sudo passwd -l root` se quiser travar de vez).
- **Não há regra de firewall redundante** para limpar — as três regras abertas
  são as necessárias. Uma versão anterior deste runbook previa "limpeza de
  regras redundantes": não se aplica.
- `(a confirmar)` — se alguma senha de root já circulou em texto plano. Não há
  registro disso no repositório; se houve, rotacione por precaução.

### Origem/CSRF nas escritas com cookie

Desde 03/11/2026 a API valida `Origin`/`Referer` nas escritas autenticadas por
`foodie_session`. As origens aceitas vêm de `PUBLIC_BASE_URL` e
`APP_ALLOWED_ORIGINS` (lista separada por vírgula). O Compose de deploy monta o
padrão com o domínio base, os quatro subdomínios de papel e a API a partir de `FOODIE_DOMAIN`.

- **Novo domínio ou subdomínio:** acrescente em `APP_ALLOWED_ORIGINS` no `deploy/.env`
  e recrie a API (`docker compose up -d api`).
- **Não afeta** mobile/Bearer, curl, smokes, chamadas servidor-a-servidor nem
  `/webhooks/*`: esses não enviam cookie de sessão.
- **Sintoma de origem faltando:** escrita com cookie responde **403** e o log mostra
  `Origem recusada em <método> <rota>: <origem>`.

## 13. Dois ambientes: staging e produção (16/11/2026)

> **Estado:** preparado no repositório (PR `ops/ambiente-producao`). A produção **ainda não existe** na
> VPS. Desenho: `docs/superpowers/specs/2026-11-16-ambiente-producao-design.md`; roteiro completo,
> passo a passo: `docs/superpowers/plans/2026-11-16-ambiente-producao.md` (Partes B a D).

Os dois ambientes usam o **mesmo** `docker-compose.yml`, como projetos Compose separados. Só dividem a
máquina:

| | Staging | Produção |
| --- | --- | --- |
| Projeto Compose | `foodie-staging` | `foodie-production` |
| Árvore | `/home/deploy/foodie-platform` | `/home/deploy/foodie-production` |
| Releases | `/home/deploy/releases` | `/home/deploy/releases-production` |
| `.env` | `deploy/.env` da árvore | `deploy/.env` da árvore (modelo: `deploy/.env.production.example`) |
| Memória (api / db / web) | 640 MB / 256 MB / 256 MB | 1.280 MB / 512 MB / 384 MB |
| CPU | 1 núcleo por serviço | sem limite |
| Backup no R2 | `foodie-backup-r2.timer`, 06:00 UTC, prefixo `foodie/` | `foodie-production-backup-r2.timer`, 05:30 UTC, prefixo `foodie-production/` |

**O nome do projeto vem do `.env`** (`COMPOSE_PROJECT_NAME`), não do `docker-compose.yml`. Sem ele, o
Compose usaria o nome da pasta (`deploy`) e subiria um banco **vazio**. O `deploy.sh` para antes de
alterar qualquer coisa se a variável faltar ou estiver errada. Antes do primeiro deploy com o Compose
novo, o staging precisa dela:

```bash
cd /home/deploy/foodie-platform/deploy && grep -q '^COMPOSE_PROJECT_NAME=' .env || printf '\nCOMPOSE_PROJECT_NAME=foodie-staging\n' >> .env
grep -c '^COMPOSE_PROJECT_NAME=foodie-staging$' .env   # tem de dar 1
```

### Publicar

- **Staging:** como sempre (botão **Deploy - Foodie** ou `.\deploy\release.ps1`).
- **Produção:** botão **Deploy - Foodie (produção)** (confirmação `PUBLICAR PRODUCAO`) ou, do PC,
  `.\deploy\release.ps1 -Ambiente production -Sha <commit>`.
- **Regra de promoção:** a produção só aceita o commit que está no `.deployed` do staging. Para uma
  emergência, `FOODIE_PROMOCAO_FORCADA=1` (fica registrado no log do deploy).
- **Uma publicação por vez na VPS**, de qualquer ambiente (trava em `/home/deploy/.deploy.lock`): os
  builds disputam os mesmos 2 núcleos. Publique na produção fora do horário de pico.
- **Teste de carga** não roda mais no staging depois da virada: dividiria a CPU com a produção.

### Antes de publicar: o `.env` é conferido

O `deploy.sh` roda `deploy/conferir-env.sh <ambiente>` antes de alterar qualquer coisa. Na produção ele
para se, por exemplo, o domínio for de staging, `PAYMENTS_REQUIRE_TEST_ACCOUNTS` não for `false`, o
e-mail estiver em modo `log`, faltar um segredo do Mercado Pago ou **algum segredo for igual ao do
staging**. Só os nomes das variáveis aparecem na saída, nunca os valores. Para conferir sem publicar:

```bash
cd /home/deploy/foodie-platform/deploy && bash conferir-env.sh production /home/deploy/foodie-production/deploy/.env /home/deploy/foodie-platform/deploy/.env
```

### Implantação inicial da produção (uma vez)

O `seed` e o `load:setup` **recusam** rodar na produção. O que a produção precisa antes da primeira
loja (administrador e planos de assinatura) vem da `implantacao:inicial`. Dentro da sessão SSH na VPS:

```bash
cd /home/deploy/foodie-production/deploy
read -rs ADMIN_PASSWORD && export ADMIN_PASSWORD   # digite a senha: não aparece na tela nem fica no histórico
export ADMIN_NAME='<nome>' ADMIN_EMAIL='<e-mail>'
export PLANOS_JSON='[{"nome":"<plano>","precoCentavos":<centavos>,"dias":30}]'
docker compose --profile tools run --rm --build -e ADMIN_NAME -e ADMIN_EMAIL -e ADMIN_PASSWORD -e PLANOS_JSON seed pnpm --filter @foodie/tools implantacao:inicial
unset ADMIN_PASSWORD
```

Pode rodar de novo: um administrador que já existe não tem a senha trocada, e os planos são
atualizados pelo nome. Nomes e preços dos planos de produção `(a confirmar com o Werner)`.

### Ligar o acesso público (janela com o StoryVerse)

A porta 443 é do Caddy de borda (`/home/deploy/edge`), dividido com o StoryVerse. Referência dos blocos
do Foodie: `platform/deploy/edge/Caddyfile.foodie.example`. A rede `foodie-production_default` só
existe depois do primeiro deploy da produção, então isto vem **depois** dele:

```bash
cd /home/deploy/edge
cp Caddyfile Caddyfile.bak-$(date +%Y%m%d-%H%M) && cp docker-compose.yml docker-compose.yml.bak-$(date +%Y%m%d-%H%M)
# editar: blocos da produção no Caddyfile; rede externa foodie-production_default no docker-compose.yml
docker run --rm -v /home/deploy/edge/Caddyfile:/etc/caddy/Caddyfile:ro caddy:2 caddy validate --config /etc/caddy/Caddyfile
docker compose up -d     # recria o Caddy: alguns segundos sem 443 para todos os projetos
```

Depois, conferir nesta ordem: staging do Foodie, StoryVerse (site, API e QA), Umami e, por fim, a
produção. Se algo que funcionava não voltar em 2 minutos, restaurar os dois `.bak` e subir de novo.

### Diagnóstico com dois ambientes

Todo comando `docker compose` roda **dentro da pasta `deploy/` do ambiente**: é o `.env` dela que
escolhe o projeto. `backup.sh` e `restore.sh` seguem a mesma regra.

```bash
docker ps --format 'table {{.Names}}\t{{.Status}}' | grep foodie-
docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' | grep foodie-
cat /home/deploy/foodie-platform/.deployed /home/deploy/foodie-production/.deployed
```

## 12. Onde pedir ajuda

- **Documentação do projeto:** `docs/ESTADO_ATUAL.md`,
  `docs/PLANO_EPICOS.md`
- **Publicar um release:** `platform/deploy/release.ps1` (no PC) e
  `platform/deploy/deploy.sh` (na VPS) — seção 4
- **Deploy em detalhe:** `platform/deploy/README.md`
- **Contexto e regras do projeto:** `.hermes.md`
- **Estado do sistema:** `curl .../ready`, `docker compose ps`,
  `docker compose ls -a`
- **Assistente (IA):** descreva o sintoma, o que já foi tentado e cole a saída
  dos comandos da seção 6.

# Guia de Execução Local e Deployment — Chronicles RPG

Este documento detalha todos os passos necessários para configurar o ambiente de desenvolvimento local, executar os testes, construir imagens de container Docker multi-stage e realizar o deploy da aplicação Chronicles em produção.

---

## 1. Pré-requisitos

Para executar a aplicação localmente sem Docker:
- **Node.js:** Versão 20+ ou 22 LTS e **npm** (para o frontend).
- **Java JDK 21:** O projeto utiliza Java 21 LTS (`eclipse-temurin:21`).
  > **Atenção (JAVA_HOME):** O wrapper Maven (`./mvnw`) utiliza a versão do Java apontada pela variável de ambiente `JAVA_HOME`. Se a sua máquina tiver um JDK global mais recente (ex: Java 25 ou 26), verifique e aponte `JAVA_HOME` para um JDK 21 antes de compilar localmente, ou utilize os containers Docker que já fixam o Java 21.
- **Docker & Docker Compose:** Versão 24+ ou Docker Desktop atualizado.
- **Maven Global:** **Não é necessário**. O projeto possui o wrapper Maven oficial (`backend/mvnw` e `backend/mvnw.cmd`) versionado no repositório.

---

## 2. Execução Local para Desenvolvimento (Dev Stack)

### Passo 1: Clonar o Repositório e Configurar Variáveis
```bash
git clone https://github.com/theduts/chronicles.git
cd chronicles
cp .env.example .env  # obrigatório: preencha JWT_SECRET_KEY (openssl rand -base64 32) e credenciais
```

### Passo 2: Iniciar Banco de Dados e Storage Local (Dev Compose)
O projeto disponibiliza um Docker Compose exclusivo para desenvolvimento que inicia o PostgreSQL 16 na porta host **4321** (evitando conflito com instalações na porta padrão 5432) e o MinIO (S3 compatível) nas portas 9000 e 9001:
```bash
docker compose -f docker/docker-compose.yml up -d
```

### Passo 3: Iniciar o Backend Spring Boot
Como o Spring Boot não carrega arquivos `.env` diretamente da raiz por padrão, as variáveis de ambiente devem ser exportadas na sessão do terminal antes de iniciar:

No Linux/macOS:
```bash
cd backend
set -a; source ../.env; set +a
./mvnw spring-boot:run
```

No Windows PowerShell:
```powershell
cd backend
Get-Content ..\.env | Where-Object { $_ -notmatch '^\s*#' -and $_ -match '=' } | ForEach-Object { $k,$v = $_.Split('=',2); [Environment]::SetEnvironmentVariable($k.Trim(), $v.Trim().Trim('"'), 'Process') }
.\mvnw.cmd spring-boot:run
```
- **Migrações de Banco:** O Flyway aplica todas as migrações SQL (`db/migration/V1__...` até `V5__...`) automaticamente na inicialização. Não há comando manual de migração.
- **Swagger / OpenAPI:** Disponível em `http://localhost:8080/swagger-ui.html`
- **OpenAPI Schema JSON:** Disponível em `http://localhost:8080/v3/api-docs`

### Passo 4: Iniciar o Frontend React (Vite)
Em outro terminal, no diretório `frontend/`:
```bash
cd frontend
npm install
npm run dev
```
- O servidor de desenvolvimento do Vite inicia na porta **4000** (`http://localhost:4000`), configurada no `vite.config.ts`.
- O backend já possui permissão de CORS configurada para `http://localhost:4000` por padrão.

---

## 3. Variáveis de Ambiente

| Variável | Obrigatória em Prod? | Padrão Local | Descrição e Finalidade |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | Sim | `jdbc:postgresql://localhost:4321/chronicles` | URL JDBC de conexão com o PostgreSQL (em prod, apontar para o Supabase). |
| `SPRING_DATASOURCE_USERNAME` | Sim | `postgres` | Usuário do banco de dados PostgreSQL. |
| `SPRING_DATASOURCE_PASSWORD` | Sim | `postgres` | Senha do banco de dados PostgreSQL. |
| `JWT_SECRET_KEY` | **SIM (CRÍTICA)** | *Nenhum (obrigatória via .env / env var)* | **Chave HMAC-SHA em Base64 de pelo menos 32 bytes (256 bits) para assinatura dos tokens JWT. Gere com `openssl rand -base64 32`. Em produção, NUNCA utilize valores previsíveis.** |
| `JWT_EXPIRATION_MS` | Não | `86400000` (24 horas) | Tempo de vida dos tokens de autenticação em milissegundos. |
| `CORS_ALLOWED_ORIGINS` | Sim | `http://localhost:3000,http://localhost:4000,http://localhost:5173` | Lista separada por vírgulas das URLs autorizadas a consumir a API. |
| `MINIO_ENDPOINT` | Não | `http://localhost:9000` | Endpoint da API S3 / MinIO para upload de imagens de fichas e avatares. |
| `MINIO_ACCESS_KEY` | Sim | *Nenhum (definir via .env / env var)* | Access Key do MinIO / bucket S3 (ex: `minioadmin` no compose local). |
| `MINIO_SECRET_KEY` | Sim | *Nenhum (definir via .env / env var)* | Secret Key do MinIO / bucket S3 (ex: `minioadmin` no compose local). |
| `MINIO_BUCKET_NAME` | Não | `chronicles` | Nome do bucket para armazenamento de mídias. |
| `MAIL_HOST` / `MAIL_PORT` | Para a recuperação de senha | *vazio* / `587` | Servidor SMTP (STARTTLS obrigatório). Gmail: `smtp.gmail.com` e `587`. Sem `MAIL_HOST` e `MAIL_USER` a aplicação sobe normalmente, mas nenhum e-mail sai. |
| `MAIL_USER` / `MAIL_PASSWORD` | Para a recuperação de senha | *vazio* | Credenciais do SMTP. No Gmail, `MAIL_PASSWORD` é uma **senha de app** (exige verificação em duas etapas), não a senha da conta. |
| `MAIL_FROM_ADDRESS` / `MAIL_FROM_NAME` | Não | *`MAIL_USER`* / `Chronicles Support` | Remetente dos e-mails. No Gmail o endereço precisa ser a própria conta (ou um alias verificado em "Enviar como"), senão o Gmail o reescreve. |
| `APP_FRONTEND_URL` | Sim | `http://localhost:4000` | URL pública do frontend, base do link de redefinição de senha enviado por e-mail. Em produção, o endereço real (que também deve estar em `CORS_ALLOWED_ORIGINS`). |
| `MAIL_LOG_LINKS` | Não | `true` (o perfil `prod` força `false`) | Sem SMTP configurado, escreve o link de redefinição no log para testar o fluxo. O link é um segredo: nunca ativar em produção. |
| `VITE_API_URL` | Sim (no build) | `http://localhost:8080` | URL base do backend. **Bakeada no build do frontend** pelo Vite. |
| `VITE_MEDIA_PUBLIC_BASE_URL` | Sim (no build) | *Nenhum* | Deve ser igual a `MEDIA_PUBLIC_BASE_URL` do backend. **Bakeada no build do frontend** pelo Vite; mudar exige rebuild. Sem ela, excluir/substituir imagem após recarregar a página não libera quota. |

### 3.1. Configuração de Armazenamento e Imagens (S3 / Supabase / MinIO)

Para a arquitetura de armazenamento, provisionamento do bucket no Supabase Storage e detalhes do pipeline de imagens, consulte o guia completo em [docs/storage/README.md](docs/storage/README.md).

As variáveis de ambiente dedicadas a armazenamento e cotas de mídia são:
- `MEDIA_PUBLIC_BASE_URL`: URL pública base para acesso anônimo às imagens do bucket (ex: `https://<projeto>.supabase.co/storage/v1/object/public/chronicles` ou `http://localhost:9000/chronicles`).
- `MINIO_REGION`: Região S3 do provedor de storage (ex: região do projeto Supabase).
- `MINIO_BOOTSTRAP_BUCKET`: `true` apenas em desenvolvimento local para criar e aplicar política pública no MinIO; em produção deve ser `false`.
- `MEDIA_QUOTA_PERSONAL_BYTES`: Cota de armazenamento pessoal por usuário (padrão: `31457280` bytes = 30 MB).
- `MEDIA_QUOTA_CAMPAIGN_BYTES`: Cota de armazenamento por campanha do Mestre (padrão: `104857600` bytes = 100 MB).
- `MEDIA_MAX_CONCURRENT_DECODES`: Máximo de slots simultâneos no semáforo de decodificação de imagens para proteção de memória/CPU (padrão: `2`).

---

## 4. Construção e Execução de Imagens Docker (Produção / UAT)

As imagens do backend e frontend são totalmente independentes e construídas a partir de seus próprios contextos.

### 4.1. Imagem do Backend (Spring Boot 3 / Java 21)
Construção multi-stage (`eclipse-temurin:21-jdk-alpine` -> `eclipse-temurin:21-jre-alpine` com usuário non-root `spring`):
```bash
docker build -t chronicles-backend:uat ./backend
```
Execução do container backend:
```bash
docker run -d \
  --name chronicles-backend \
  -p 8080:8080 \
  -e SPRING_DATASOURCE_URL="jdbc:postgresql://host.docker.internal:4321/chronicles" \
  -e SPRING_DATASOURCE_USERNAME="postgres" \
  -e SPRING_DATASOURCE_PASSWORD="postgres" \
  -e JWT_SECRET_KEY="<gerar_com: openssl rand -base64 32>" \
  -e MINIO_ENDPOINT="http://host.docker.internal:9000" \
  -e MINIO_ACCESS_KEY="minioadmin" \
  -e MINIO_SECRET_KEY="minioadmin" \
  -e MINIO_BUCKET_NAME="chronicles" \
  -e MINIO_BOOTSTRAP_BUCKET="false" \
  -e CORS_ALLOWED_ORIGINS="http://localhost:80,http://localhost:4000" \
  chronicles-backend:uat
```

### 4.2. Imagem do Frontend (Vite + Nginx)
Construção multi-stage (`node:22-alpine` -> `nginx:1.27-alpine` com fallback SPA `try_files`):
> **Importante:** O Vite embute o valor de `VITE_API_URL` estaticamente no bundle JavaScript durante o comando `npm run build`. Portanto, passar essa variável em tempo de execução (`docker run -e`) não tem efeito. Se a URL da API mudar, o container deve ser rebuildado passando `--build-arg`:

```bash
# VITE_MEDIA_PUBLIC_BASE_URL deve ser igual a MEDIA_PUBLIC_BASE_URL do backend; é embutida em build time (Vite),
# então mudar exige rebuild.
docker build \
  --build-arg VITE_API_URL="http://localhost:8080" \
  --build-arg VITE_MEDIA_PUBLIC_BASE_URL="http://localhost:9000/chronicles" \
  -t chronicles-frontend:uat \
  ./frontend
```
Execução do container frontend:
```bash
docker run -d \
  --name chronicles-frontend \
  -p 80:80 \
  chronicles-frontend:uat
```

---

## 5. Topologia de Produção

- **Containers de Aplicação:** Apenas `chronicles-backend` e `chronicles-frontend` rodam em containers de produção.
- **Banco de Dados Gerenciado:** Em produção, **não há container de banco de dados**. O backend conecta-se diretamente a uma instância gerenciada de PostgreSQL no **Supabase** via `SPRING_DATASOURCE_URL`.
- **Armazenamento de Arquivos:** Pode utilizar o Supabase Storage ou serviço compatível com AWS S3.
- **Dev-Only Compose:** O arquivo `docker/docker-compose.yml` destina-se exclusivamente ao desenvolvimento local.

---

## 6. Considerações de Arquitetura e Segurança

- **Nginx Master vs. Worker Privileges:** A imagem `nginx:alpine` inicia o processo master como root para realizar o bind na porta 80 e, em seguida, executa os processos workers (que atendem requisições HTTP) com privilégios reduzidos. Essa abordagem padrão é segura e dispensa configurações intrusivas de capabilities.
- **Encaminhamento de IP (Forwarded Headers):** O backend usa `server.forward-headers-strategy: native` (RemoteIpValve do Tomcat). O cabeçalho `X-Forwarded-For` só é aceito quando a conexão vem de um proxy confiável (por padrão: redes privadas `10/8`, `172.16/12`, `192.168/16`, loopback, link-local `169.254/16`, CGNAT `100.64/10` e IPv6 privado/link-local) e é lido da direita para a esquerda, descartando valores forjados pelo cliente. Isso cobre, sem configuração extra:
  - backend exposto direto na internet (o cabeçalho é ignorado e vale o IP da conexão);
  - backend atrás de Nginx/Traefik no mesmo host, Docker, Kubernetes ou balanceadores de plataforma que conectam por rede privada.
  - **Única configuração necessária:** se o proxy à frente conectar por **IP público** (ex.: Cloudflare apontando direto para o backend), definir `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` com uma regex dos IPs desse proxy. Sem isso, todos os usuários aparecem com o IP do proxy e os limites por IP passam a valer para todos juntos.
  - **Não usar `framework`:** nesse modo o Spring confia no primeiro valor do cabeçalho, que o cliente escreve, e qualquer um contorna os rate limits por IP (verificado em 2026-12-04; ver `decisions/info_alteration.md` §5.4). Os testes `ForwardedHeadersTrustedProxyTest` e `ForwardedHeadersDirectExposureTest` falham se a estratégia voltar para `framework`.

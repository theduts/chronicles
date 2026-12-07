# Armazenamento e Pipeline de Imagens — Chronicles

Este documento descreve a arquitetura, o fluxo de imagens, a configuração do MinIO e do Supabase Storage, os roteiros de teste manual e as políticas de limpeza do Chronicles.

---

## 1. Fluxo de Imagens e Pipeline Único

Todas as imagens do sistema entram exclusivamente pela API backend:
- Upload multipart: `POST /api/uploads/images`
- Importação por link: `POST /api/uploads/images/from-url`

O backend executa:
1. **Rate limit preventivo**: máximo de 30 envios/hora por usuário (contando recusas).
2. **Checagem de escopo e cota**: valida dono/Mestre da campanha e confere limite de 30 MB (pessoal) ou 100 MB (campanha) antes de ler bytes.
3. **Pipeline de validação e sanitização**:
   - Detecção por número mágico e inspeção de chunks (bloqueia SVG, HTML, scripts e formatos inválidos).
   - Rejeição estrita de animações (APNG e WebP animado).
   - Limite de 25 megapixels e redimensionamento proporcional se maior que 2048x2048 px.
   - Recodificação limpa em PNG (se houver transparência) ou JPEG (se opaco). O armazenamento nunca guarda WebP nem dados originais crus.
4. **Persistência**: salva metadados em `media_assets` e envia o arquivo recodificado ao bucket via `FileStorageService`.
5. **Entrega pública**: a API responde com `{ "key": "uuid.png", "url": "..." }`. A URL é construída a partir de `MEDIA_PUBLIC_BASE_URL`. A API backend não serve bytes de imagem diretamente, fechando o vetor de consumo de CPU/banda da aplicação.

---

## 2. MinIO Local (Desenvolvimento e Docker Compose)

No ambiente local, o MinIO roda no Docker Compose (porta 9000 para API S3 e 9001 para console web).

- `minio.bootstrap-bucket=true`: no início da aplicação (`@PostConstruct`), o backend verifica se o bucket `chronicles` existe e o cria se necessário.
- Em seguida, aplica uma política pública de leitura (`s3:GetObject` irrestrito sobre os objetos). O bucket raiz não permite listagem anônima (`s3:ListBucket`).

---

## 3. Checklist de Configuração do Supabase Storage (Produção)

No Supabase de produção, o backend **nunca** administra nem altera políticas de bucket (`minio.bootstrap-bucket=false`, D-13). As permissões e limites são aplicados pelo administrador.

### Passo 1: Executar o Script SQL de Provisionamento
Execute o script [supabase-bucket.sql](file:///c:/Users/murilo.dutra/Documents/chronicles/docs/storage/supabase-bucket.sql) no SQL Editor do Supabase:
```sql
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('chronicles', 'chronicles', true, 5242880, ARRAY['image/png', 'image/jpeg'])
ON CONFLICT (id) DO UPDATE SET
    public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;
```

### Passo 2: Criar Chaves S3 no Supabase
1. No dashboard do Supabase, acesse **Project Settings > Storage > S3 Credentials**.
2. Gere um par de Access Key e Secret Key com escopo de storage.

### Passo 3: Configurar Variáveis de Ambiente no Backend
```bash
MINIO_URL=https://<seu-projeto>.supabase.co/storage/v1/s3
MINIO_REGION=<regiao-do-projeto>
MINIO_BUCKET_NAME=chronicles
MINIO_BOOTSTRAP_BUCKET=false
MINIO_ACCESS_KEY=<sua-access-key>
MINIO_SECRET_KEY=<sua-secret-key>
MEDIA_PUBLIC_BASE_URL=https://<seu-projeto>.supabase.co/storage/v1/object/public/chronicles
MEDIA_QUOTA_PERSONAL_BYTES=31457280
MEDIA_QUOTA_CAMPAIGN_BYTES=104857600
MEDIA_MAX_CONCURRENT_DECODES=2
```

### Passo 4: Configurar a base pública no build do Frontend

O frontend só reconhece quais URLs salvas apontam para o nosso storage (e portanto pode liberar a quota ao excluir/substituir uma imagem) se conhecer a base pública:

```bash
VITE_MEDIA_PUBLIC_BASE_URL=https://<seu-projeto>.supabase.co/storage/v1/object/public/chronicles
```

- Deve ser **igual** a `MEDIA_PUBLIC_BASE_URL` do backend.
- É embutida em build time pelo Vite: no Docker, passe `--build-arg VITE_MEDIA_PUBLIC_BASE_URL=...` (ver `docs/DEPLOYMENT.md`); mudar exige rebuild.
- **Se omitida:** a base só é aprendida a partir de um upload feito na sessão atual. Após recarregar a página, `keyFromUrl` retorna `null` e excluir ou substituir uma imagem já salva **não libera quota** (o usuário continua vendo "Remova imagens para liberar espaço").

---

## 4. Roteiro manual FR-IMG-09

Para validar a compatibilidade de ponta a ponta com o Supabase antes do lançamento oficial:

1. Aponte um backend de teste local para o bucket de teste do Supabase utilizando as variáveis de ambiente acima.
2. Envie um PNG e um JPEG via `POST /api/uploads/images`.
3. Abra as URLs retornadas em uma janela anônima do navegador: ambas devem exibir a imagem sem necessidade de autenticação.
4. Execute `curl -I <url>` em cada imagem e anote os cabeçalhos retornados, confirmando:
   - `Content-Type: image/png` ou `image/jpeg`
   - Presença ou ausência de `X-Content-Type-Options: nosniff`
5. Tente realizar um upload direto com MIME inválido (ex: `.txt` ou `.webp`) e um arquivo superior a 5 MB no Supabase e comprove que o bucket os rejeita.
6. Registre os resultados e cabeçalhos no documento `VERIFICATION.md` da fase.
   *(Nota: o cliente Java do MinIO recusava o endpoint do Supabase, que tem caminho (`no path allowed in endpoint`). O backend usa o AWS SDK v2 (`S3Config` + `S3FileStorageService`, com path-style e checksums só quando exigidos), que funciona com o Supabase e com o MinIO local; `S3EndpointWithPathTest` cobre o endpoint com caminho. As propriedades mantêm o prefixo `minio.*`/`MINIO_*` por compatibilidade.)*

---

## 5. Riscos Aceitos

- **Ausência de `nosniff` no bucket**: A ausência do cabeçalho `X-Content-Type-Options: nosniff` diretamente na resposta do bucket S3 é um risco aceito (D-15). As imagens salvas no storage foram decodificadas e recodificadas estritamente em PNG ou JPEG pelo backend, são salvas com `Content-Type` validado e são servidas a partir de uma origem separada (storage do Supabase ou MinIO), eliminando vetores de MIME-confusion no domínio da aplicação.

---

## 6. Limpeza e Manutenção do Storage

Para manter o storage limpo e seguro sem complexidade desnecessária:

1. **Imagem enviada e nunca usada**:
   - Todo upload nasce com status `PENDING` em `media_assets`.
   - Quando o campo da entidade correspondente é salvo (Fase 12), o asset passa para `CONFIRMED`.
   - Um job diário identifica assets em `PENDING` criados há mais de 24 horas e os expurga do banco e do storage. *(Desligado por padrão até a migração dos campos na Fase 12).*
2. **Lixo no armazenamento (Reconciliação semanal)**:
   - Uma rotina semanal compara o inventário físico do bucket (`FileStorageService.list()`) com os registros de `media_assets`.
   - Objetos no bucket que não possuem correspondência no banco, ou linhas no banco sem objeto no bucket, são identificados e reconciliados.
   - **Atenção**: Arquivos enviados em versões anteriores à Fase 11 não possuem linha em `media_assets` e serão tratados como órfãos pelo job semanal após a janela de tolerância de 24h.

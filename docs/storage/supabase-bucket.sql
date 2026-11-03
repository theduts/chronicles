-- Script de provisionamento do bucket de mídia no Supabase Storage.
-- Executado uma única vez por um administrador no Supabase SQL Editor (D-13).
-- O backend do Chronicles opera com minio.bootstrap-bucket=false e nunca administra o bucket em produção.
-- image/webp é intencionalmente omitido de allowed_mime_types porque a saída do pipeline é estritamente PNG ou JPEG.

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('chronicles', 'chronicles', true, 5242880, ARRAY['image/png', 'image/jpeg'])
ON CONFLICT (id) DO UPDATE SET
    public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;

-- Imagem do produto (PIC-21).
-- O arquivo fica numa pasta do servidor (app.upload.dir); aqui guardamos so o NOME do arquivo.
-- NULL porque os produtos que ja existem nao tem imagem.

ALTER TABLE produto ADD COLUMN imagem VARCHAR(255) NULL;

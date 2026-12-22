-- Marca nova (decisão do dono em 22/12/2026): Foodie passa a se chamar Feastly.
-- Troca só o nome dentro das páginas (Sobre, Termos, Privacidade, Reembolso), sem apagar edições
-- feitas no painel. REPLACE diferencia maiúsculas, então endereços e arquivos em minúsculas não mudam.
UPDATE pages SET title = REPLACE(title, 'Foodie', 'Feastly'), body = REPLACE(body, 'Foodie', 'Feastly')
WHERE title LIKE '%Foodie%' OR body LIKE '%Foodie%';

-- O nome do negócio só muda se ainda for o antigo; o nome do recebedor Pix é dado bancário e fica como está.
UPDATE settings SET setting_value = 'Feastly' WHERE setting_key = 'business.name' AND setting_value = 'Foodie';

-- Banner de demonstração: sem isto, rodar o seed de novo criaria um segundo banner de boas-vindas.
UPDATE banners SET title = 'Bem-vindo ao Feastly' WHERE title = 'Bem-vindo ao Foodie';

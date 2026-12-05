-- =====================================================================
-- Chronicles RPG - Migration V15: Reparo de encoding UTF-8 dos catálogos oficiais
-- Reaplica os seeds de system_rules (V2 + V10) e repara bestiary_monsters (V3)
-- caso o banco tenha sido populado originalmente com caracteres corrompidos ('??').
-- Idempotente: em bancos íntegros, mantém os UUIDs de bestiary_monsters intactos.
-- =====================================================================

-- 1. Re-upsert dos 9 compêndios oficiais de system_rules em UTF-8 limpo (V2)
-- =====================================================================
-- Chronicles RPG - Migration V2: Seed Official System Rules (Daemon)
-- Popula a tabela system_rules com os compêndios oficiais de regras
-- =====================================================================

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'racas',
    'Catálogo de Raças Daemon',
    'Modificadores de atributos, perícias bônus e aprimoramentos raciais.',
    $JSON${"humanos": {"id": "humano", "nome": "Humano", "modificadores_atributos": {}, "pericias_bonus": {}, "pontos_aprimoramento_extra": 1, "pontos_pericia_extra": 20}, "anoes": {"id": "anao", "nome": "Anão", "modificadores_atributos": {"FOR": 2, "CON": 2, "DEX": -2, "AGI": -2}, "pericias_bonus": {"Avaliação de Objetos": 10, "Mineração": 10}, "pericias_iniciais_obrigatorias": {"Idiomas": {"Anões": 30}}, "aprimoramentos": ["Visão no Escuro Completo"]}, "elfos": {"id": "elfo", "nome": "Elfo", "modificadores_atributos": {"DEX": 2, "AGI": 2, "PER": 2, "FOR": -2, "CON": -2}, "pericias_bonus": {"Escutar": 10, "Procura": 10, "Furtividade": 10}, "pericias_iniciais_obrigatorias": {"Idiomas": {"Élfico": 30}}, "aprimoramentos": ["Visão na Penumbra"]}, "gnomos": {"id": "gnomo", "nome": "Gnomo", "modificadores_atributos": {"INT": 2, "PER": 2, "FOR": -2, "CON": -2}, "pericias_bonus": {"Escutar": 10, "Ciências Proibidas": {"Alquimia": 10}}, "pericias_iniciais_obrigatorias": {"Idiomas": {"Gnomo": 30}}, "aprimoramentos": ["Visão no Escuro", "Visão na Penumbra"]}, "meio_elfos": {"id": "meio_elfo", "nome": "Meio-Elfo", "modificadores_atributos": {"DEX": 1, "AGI": 1}, "pericias_bonus": {"Escutar": 5, "Procura": 5, "Furtividade": 5}, "pericias_iniciais_obrigatorias": {"Idiomas": {"Élfico": 15}}, "aprimoramentos": ["Visão na Penumbra"]}, "halflings": {"id": "halfling", "nome": "Halfling", "modificadores_atributos": {"AGI": 3, "DEX": 3, "FOR": -4, "CON": -2}, "pericias_bonus": {"Furtividade": 10, "Esportes": {"Escalada": 10, "Arremesso": 5}, "Armas Brancas de Longo Alcance": 5}, "pericias_iniciais_obrigatorias": {"Idiomas": {"Halfling": 30}}, "aprimoramentos": null}}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'aprimoramentos',
    'Aprimoramentos Positivos e Negativos',
    'Vantagens e desvantagens do Sistema Daemon com custos e efeitos.',
    $JSON${"acerto_critico": {"id": "acerto_critico", "name": "Acerto Crítico Aprimorado", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Adiciona +1d6 de dano extra a um acerto crítico, aplicado a uma arma específica."}, {"nivel": 2, "custo": 2, "descricao": "O bônus de dano aumenta para +1d10 no acerto crítico."}, {"nivel": 3, "custo": 3, "descricao": "O bônus de dano aumenta para +2d6 no acerto crítico."}]}, "acuidade_arma": {"id": "acuidade_arma", "nome": "Acuidade com Arma", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Permite que um Guerreiro adicione seu modificador de Destreza (DEX) ao dano em vez do modificador de Força (FR) para uma arma específica."}, "ambidestria": {"id": "ambidestria", "nome": "Ambidestria", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Permite manusear armas e instrumentos com ambas as mãos com igual eficiência. Pode usar duas armas brancas ao mesmo tempo (pequenas), exceto armas de duas mãos. Não afeta perícias de Agilidade."}, "ambiente_favoravel": {"id": "ambiente_favoravel", "nome": "Ambiente Favorável (Apenas Magos)", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Raro: Recebe +1D adicional nas magias realizadas durante uma situação rara (ex: eclipse ou equinócio)."}, {"nivel": 2, "custo": 2, "descricao": "Incomum: Recebe +1D adicional nas magias realizadas durante uma situação incomum (ex: mês específico, signo, quando chove)."}, {"nivel": 3, "custo": 3, "descricao": "Comum: Recebe +1D adicional nas magias realizadas durante uma situação comum (ex: fase da lua ou estação do ano)."}, {"nivel": 4, "custo": 4, "descricao": "Frequente: Recebe +1D adicional nas magias realizadas durante uma situação frequente (ex: dia ou à noite)."}]}, "aparencia_inofensiva": {"id": "aparencia_inofensiva", "nome": "Aparência Inofensiva", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem não aparenta ser perigoso. Vence automaticamente a Iniciativa no início de um combate (exceto se o adversário já conhecer seu potencial)."}, "arma_amuleto_magico": {"id": "arma_amuleto_magico", "nome": "Arma ou Amuleto Mágico", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Possui uma arma mágica pequena ou média (+1 no dano e +10% para dividir entre ataque/defesa) ou objeto mágico simples."}, {"nivel": 2, "custo": 2, "descricao": "Possui uma arma mais poderosa (+3 no dano e +30% para dividir entre ataque/defesa), amuleto da sorte ou de proteção elemental."}]}, "arma_preferencial": {"id": "arma_preferencial", "nome": "Arma Preferencial", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "A cada nível que alcançar, o personagem ganha um bônus cumulativo de +5% em sua perícia com uma arma específica."}, "armadura_herois": {"id": "armadura_herois", "nome": "Armadura de Heróis", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "A natureza heróica protege o personagem mesmo sem armadura. Concede IP 1. Não acumula com armaduras reais."}, {"nivel": 2, "custo": 2, "descricao": "A natureza heróica protege o personagem mesmo sem armadura. Concede IP 2. Não acumula com armaduras reais."}, {"nivel": 3, "custo": 3, "descricao": "A natureza heróica protege o personagem mesmo sem armadura. Concede IP 3. Não acumula com armaduras reais."}]}, "ataque_desarmado": {"id": "ataque_desarmado", "nome": "Ataque Desarmado", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Alta capacidade de combate com o corpo. Dano desarmado de 1d6."}, {"nivel": 2, "custo": 2, "descricao": "Alta capacidade de combate com o corpo. Dano desarmado de 1d6+1."}, {"nivel": 3, "custo": 3, "descricao": "Alta capacidade de combate com o corpo. Dano desarmado de 1d6+2."}, {"nivel": 4, "custo": 4, "descricao": "Alta capacidade de combate com o corpo. Dano desarmado de 2d6."}]}, "ataque_furtivo": {"id": "ataque_furtivo", "nome": "Ataque Furtivo", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Causa +1d6 de dano adicional em pontos vitais se o alvo estiver incapaz de usar a Agilidade na defesa."}, {"nivel": 2, "custo": 2, "descricao": "Causa +2d6 de dano adicional em pontos vitais se o alvo estiver incapaz de usar a Agilidade na defesa."}, {"nivel": 3, "custo": 3, "descricao": "Causa +3d6 de dano adicional em pontos vitais se o alvo estiver incapaz de usar a Agilidade na defesa."}]}, "ataque_poderoso": {"id": "ataque_poderoso", "nome": "Ataque Poderoso", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Permite subtrair um valor da jogada de ataque corpo-a-corpo para somar ao dano (cada 5% sacrificado concede +1 no dano, limitado ao nível do personagem)."}, "atravessar": {"id": "atravessar", "nome": "Atravessar", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Se causar mais dano do que os PVs do oponente, ganha um ataque extra contra um inimigo adjacente. Limitado a uma vez por rodada."}, {"nivel": 2, "custo": 2, "descricao": "Permite novos ataques extras em sequência enquanto continuar zerando os PVs dos alvos na mesma rodada."}]}, "aumentar_magia": {"id": "aumentar_magia", "nome": "Aumentar Magia", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Dobra o alcance de uma magia (exceto toque). Requer +1 ponto de Focus e custa +1 PM extra."}, "biblioteca": {"id": "biblioteca", "nome": "Biblioteca", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Possui uma biblioteca que triplica (até o limite de 90%) o valor de 2 subgrupos específicos de perícias de conhecimento quando consultada."}, {"nivel": 2, "custo": 2, "descricao": "Possui uma biblioteca que triplica (até o limite de 90%) o valor de 6 subgrupos específicos de perícias de conhecimento quando consultada."}, {"nivel": 3, "custo": 3, "descricao": "Possui uma biblioteca que triplica (até o limite de 90%) o valor de 10 subgrupos específicos de perícias de conhecimento quando consultada."}, {"nivel": 4, "custo": 4, "descricao": "Possui uma biblioteca que triplica (até o limite de 90%) o valor de 14 subgrupos específicos de perícias de conhecimento quando consultada."}]}, "bom_senso": {"id": "bom_senso", "nome": "Bom Senso", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O Mestre avisa o jogador antes que ele realize uma ação obviamente estúpida."}, "caminho_da_floresta": {"id": "caminho_da_floresta", "nome": "Caminho da Floresta", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Atravessa qualquer tipo de vegetação rasteira e natural à velocidade normal, sem tomar dano nem sofrer penalidades. Não anula vegetações manipuladas magicamente."}, "canalizador": {"id": "canalizador", "name": "Canalizador", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 2, "descricao": "Apenas para Magos. Permite converter 6 Pontos de Vida (PV) em 1 Ponto de Magia (PM). PVs convertidos só se recuperam por descanso natural."}, {"nivel": 2, "custo": 4, "descricao": "Apenas para Magos. Permite converter 4 Pontos de Vida (PV) em 1 Ponto de Magia (PM). PVs convertidos só se recuperam por descanso natural."}]}, "classe_social": {"id": "classe_social", "name": "Classe Social", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Possui uma propriedade física como uma torre (com 5 a 6 empregados), taverna ou pequena loja, ou trabalha a serviço direto de um Nobre."}, {"nivel": 2, "custo": 2, "descricao": "Possui um pequeno castelo ou feudo, pequenas lojas, uma companhia de navegação ou possui forte relação com o burgomestre local."}, {"nivel": 3, "custo": 3, "descricao": "Pertence oficialmente à nobreza. Possui um castelo com servos, ou uma pequena cidade inteira. Pode atuar como Nobre ou Embaixador."}]}, "companheiro_animal": {"id": "companheiro_animal", "nome": "Companheiro Animal", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Acompanhado por uma criatura viva normal (80 pts de Atributo, INT máx 2, 50 pts de Perícia). A cada nível que o personagem avança, o animal ganha +5 de Atributo e +20 de Perícia."}, "contatos_e_aliados": {"id": "contatos_e_aliados", "name": "Contatos e Aliados", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Possui 1 aliado ou contato NPC importante para o personagem em um ramo específico."}, {"nivel": 2, "custo": 2, "descricao": "Possui 2 aliados ou contatos NPCs importantes para o personagem em ramos específicos."}, {"nivel": 3, "custo": 3, "descricao": "Possui 4 aliados ou contatos NPCs importantes para o personagem em ramos específicos."}, {"nivel": 4, "custo": 4, "descricao": "Possui 8 aliados ou contatos NPCs importantes para o personagem em ramos específicos."}]}, "coracao_de_guerreiro": {"id": "coracao_de_guerreiro", "nome": "Coração de Guerreiro", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Recebe um bônus de +25% em todos os testes de resistência baseados em Constituição (CON) para resistir à fadiga gerada por batalhas."}, "coragem": {"id": "coragem", "nome": "Coragem", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Totalmente desprovido de medos convencionais. Dobra a porcentagem final em testes baseados em Força de Vontade (WILL) contra horror ou magias de medo."}, "corpo_fechado": {"id": "corpo_fechado", "nome": "Corpo Fechado", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Uma vez por sessão, ao sofrer qualquer dano/ferimento, pode fazer um teste de CON. Se for bem-sucedido, o personagem ignora e não perde nenhum PV do ataque."}, "corpo_maleavel": {"id": "corpo_maleavel", "name": "Corpo Maleável", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Reduz em 1d6 o dano sofrido por contusões (quedas, socos, impactos). Ganha +10% em Escalada e testes para escapar de amarras/algemas. Limita a FR máxima para 12."}, "divida_gratidao": {"id": "divida_gratidao", "nome": "Dívida de Gratidão", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Um NPC deve favores menores (descontos, testemunhos) que não o prejudiquem."}, {"nivel": 2, "custo": 2, "descricao": "Um NPC deve favores maiores (informações sigilosas, serviços sujos), mesmo que o coloquem em perigo."}, {"nivel": 3, "custo": 3, "descricao": "Alguém deve a vida ao personagem e fará de tudo para ajudar, independentemente das consequências."}]}, "eloquente": {"id": "eloquente", "nome": "Eloquente", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Concede um bônus de +25% em testes de Etiqueta, Impressionar, Lábia e Liderança."}, "empatia_animais": {"id": "empatia_animais", "nome": "Empatia com Animais", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Animais selvagens normais não atacam o personagem espontaneamente e não se assustam com sua presença."}, "equipamento_inicial": {"id": "equipamento_inicial", "nome": "Equipamento Inicial", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem inicia com um bem de alta qualidade a sua escolha, sujeito à aprovação do Mestre."}, "especializacao_arma": {"id": "especializacao_arma", "nome": "Especialização em Arma", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Concede bônus de +1 no dano para cada dois níveis do personagem com uma arma escolhida."}, {"nivel": 2, "custo": 2, "descricao": "Concede bônus constante de +2 no dano com uma arma escolhida."}]}, "esquiva_sobrenatural": {"id": "esquiva_sobrenatural", "nome": "Esquiva Sobrenatural", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem retém seu valor de Agilidade na defesa mesmo se for pego desprevenido ou atacado por oponentes invisíveis."}, "estender_magia": {"id": "estender_magia", "nome": "Estender Magia", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Dobra a duração de uma magia. Exige +1 ponto de Focus e custa +1 PM extra."}, "evasao": {"id": "evasao", "nome": "Evasão", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Se passar em teste de Agilidade contra ataque mágico/explosão que causaria metade do dano num sucesso, não recebe dano algum. Não funciona indefeso."}, "fama": {"id": "fama", "nome": "Fama", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Líder ou herói reconhecido de um pequeno vilarejo."}, {"nivel": 2, "custo": 2, "descricao": "Reconhecido em alguns vilarejos ou uma cidade pequena."}, {"nivel": 3, "custo": 3, "descricao": "Reconhecido em cidades pequenas ou em uma metrópole."}, {"nivel": 4, "custo": 4, "descricao": "Reconhecido em várias metrópoles, em um estado ou região inteira."}]}, "familia_mentor_honrado": {"id": "familia_mentor_honrado", "nome": "Família ou Mentor Honrado", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O respeito e prestígio vêm do nome de sua linhagem ou da reputação heróica de seu mentor."}, "familiares": {"id": "familiares", "nome": "Familiares (Apenas Conjuradores)", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Vínculo com um animal mágico que dá habilidades a até 1m (ex: gato dá +10% furtividade). Evolui com o nível do personagem."}, "imunidade_venenos": {"id": "imunidade_venenos", "nome": "Imunidade a Venenos", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 2, "descricao": "Totalmente imune a venenos naturais; ganha bônus de +1D contra venenos mágicos ou alquímicos."}, {"nivel": 2, "custo": 3, "descricao": "Imune a venenos naturais e artificiais; ganha +2D de proteção contra venenos mágicos."}]}, "inimigo_favorito": {"id": "inimigo_favorito", "nome": "Inimigo Favorito", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Escolhe um tipo de criatura. Recebe +10% em perícias utilitárias (Escutar, Rastreio, Furtividade) e +2 no dano de armas contra ela."}, "magia_sem_gestos": {"id": "magia_sem_gestos", "nome": "Magia Sem Gestos", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Permite conjurar magias sem mover as mãos, aumentando o custo em +2 PMs."}, "magia_silenciosa": {"id": "magia_silenciosa", "nome": "Magia Silenciosa", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Permite conjurar magias sem falar, mesmo se estiver mudo, aumentando o custo em +1 PM."}, "maximizar_magia": {"id": "maximizar_magia", "nome": "Maximizar Magia", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Garante efeito numérico máximo (dano/cura) de uma magia. Exige +2 pontos de Focus e aumenta o custo de PMs em 50%."}, "memoria_eidetica": {"id": "memoria_eidetica", "nome": "Memória Eidética", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem se lembra perfeitamente de tudo o que vê ou ouve. Em estresse, exige teste de Percepção para absorver."}, "montaria": {"id": "montaria", "nome": "Montaria", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Concede uma montaria simples (Aprimoramento não-canônico)"}, "montaria_especial": {"id": "montaria_especial", "nome": "Montaria Especial", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Exige Pontos de Fé. Concede um cavalo de guerra inteligente e leal que ganha PV, IP e atributos baseados no nível do cavaleiro."}, "movimento_rapido": {"id": "movimento_rapido", "nome": "Movimento Rápido", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Aumenta a velocidade terrestre do personagem em +3 m/s. Não funciona com carga ou armadura pesada."}, "olhar_verdade": {"id": "olhar_verdade", "nome": "Olhar da Verdade", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Descobre se alguém mente ao olhar nos olhos (vencendo teste resistido de WILL vs WILL). Não funciona contra seres sobrenaturais."}, "patrono": {"id": "patrono", "nome": "Patrono", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "O personagem trabalha para um indivíduo ou organização poderosa (nobre, ordem, clube, etc.). Fornece equipamentos, armamentos e financiamento limitados em troca do cumprimento obrigatório de missões e ordens."}, "poderes_magicos": {"id": "poderes_magicos", "name": "Poderes Mágicos", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Estudante arcano iniciante. Concede nativamente 2 pontos de Focus e 1 Ponto de Magia (PM) iniciais."}, {"nivel": 2, "custo": 2, "descricao": "Conhecimentos básicos de magia. Concede nativamente 3 pontos de Focus para distribuir livremente e 2 Pontos de Magia (PM) iniciais."}, {"nivel": 3, "custo": 3, "descricao": "Mago praticante. Concede nativamente 5 pontos de Focus para distribuir livremente e 3 Pontos de Magia (PM) iniciais."}, {"nivel": 4, "custo": 4, "descricao": "Mago desenvolvido. Concede nativamente 7 pontos de Focus para distribuir livremente, 5 Pontos de Magia (PM) iniciais e adiciona +1 inimigo mortal à ficha (a cargo do Mestre)."}, {"nivel": 5, "custo": 5, "descricao": "Mago ancião e poderoso. Concede nativamente 9 pontos de Focus para distribuir livremente, 7 Pontos de Magia (PM) iniciais e adiciona +2 inimigos mortais à ficha (a cargo do Mestre)."}]}, "pontos_de_fe": {"id": "pontos_de_fe", "name": "Pontos de Fé", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Seguidor. Concede 1 Ponto de Fé/Focus inicial (+1 ponto a cada 2 níveis alcançados). Fé serve como PMs. Recupera 1 ponto por meia hora de oração em local calmo."}, {"nivel": 2, "custo": 2, "descricao": "Fiel. Concede 2 Pontos de Fé/Focus iniciais (+1 ponto a cada 2 níveis alcançados). Exige dedicação à doutrina e regras da entidade devotada."}, {"nivel": 3, "custo": 3, "descricao": "Entusiasta. Concede 3 Pontos de Fé/Focus iniciais (+1 ponto por nível avançado). Exige forte dedicação e cumprimento sério das obrigações religiosas."}, {"nivel": 4, "custo": 4, "descricao": "Fanático. Concede 5 Pontos de Fé/Focus iniciais (+1 ponto por nível avançado). Exige devoção absoluta e inflexível às leis divinas da entidade."}, {"nivel": 5, "custo": 5, "descricao": "Radical. Concede 7 Pontos de Fé/Focus iniciais (+1 ponto por nível avançado). O personagem vive estritamente sob as regras e dogmas severos da fé."}]}, "pontos_heroicos": {"id": "pontos_heroicos", "name": "Pontos Heróicos", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Corajoso. Concede 1 Ponto Heróico adicional por nível. Funcionam como PVs extras que só podem ser gastos ao executar ações comprovadamente heróicas (sujeito à aprovação do Mestre)."}, {"nivel": 2, "custo": 2, "descricao": "Valoroso. Concede 2 Pontos Heróicos adicionais por nível para absorção de dano em atos heróicos."}, {"nivel": 3, "custo": 3, "descricao": "Intrépido. Concede 3 Pontos Heróicos adicionais por nível para absorção de dano em atos heróicos."}, {"nivel": 4, "custo": 4, "descricao": "Herói. Concede 4 Pontos Heróicos adicionais por nível para absorção de dano em atos heróicos."}]}, "potencializar_magia": {"id": "potencializar_magia", "nome": "Potencializar Magia", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Permite aumentar os efeitos da magia (dano, alcance e duração) em +50%. Não afeta Testes de Resistência. O custo original em PM da magia também aumenta em +50% (arredondado para cima)."}, "rastro_invisivel": {"id": "rastro_invisivel", "nome": "Rastro Invisível", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem não deixa pegadas ou rastros em ambientes naturais e não pode ser rastreado, a menos que escolha intencionalmente deixar uma trilha."}, "reputacao": {"id": "reputacao", "name": "Reputação", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 2, "descricao": "Seu nome já foi famoso no passado e você teve seu auge. Existe uma chance de 20% de qualquer NPC encontrado reconhecer você."}, {"nivel": 2, "custo": 3, "descricao": "Seu nome foi sinônimo de terror ou revolução histórica, podendo ser citado em cantigas de bardos. Há 50% de chance de ser reconhecido."}, {"nivel": 3, "custo": 4, "descricao": "Ícone central da sociedade internacional. Biografias são escritas sobre você e o termo 'Mestre' precede seu nome. Há 90% de chance de ser reconhecido até por monstros inteligentes."}]}, "recursos_e_dinheiro": {"id": "recursos_e_dinheiro", "name": "Recursos e Dinheiro", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Concede uma renda mensal de até 100 Peças de Prata (PP). O patrimônio total acumulado do personagem equivale a cerca de 50 vezes esse valor."}, {"nivel": 2, "custo": 2, "descricao": "Concede uma renda mensal de até 200 Peças de Prata (PP) e posses proporcionais."}, {"nivel": 3, "custo": 3, "descricao": "Concede uma renda mensal de até 400 Peças de Prata (PP) e posses proporcionais."}, {"nivel": 4, "custo": 4, "descricao": "Concede uma renda mensal de até 800 Peças de Prata (PP) e posses proporcionais."}, {"nivel": 5, "custo": 5, "descricao": "Concede uma renda mensal de até 1.600 Peças de Prata (PP) e posses proporcionais."}]}, "reducao_de_dano": {"id": "reducao_de_dano", "name": "Redução de Dano", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "O personagem ignora e subtrai automaticamente 1 ponto de dano de cada ataque desferido contra ele."}, {"nivel": 2, "custo": 2, "descricao": "O personagem ignora e subtrai automaticamente 2 pontos de dano de cada ataque desferido contra ele."}, {"nivel": 3, "custo": 3, "descricao": "O personagem ignora e subtrai automaticamente 4 pontos de dano de cada ataque desferido contra ele."}]}, "resistencia_dor": {"id": "resistencia_dor", "nome": "Resistencia à Dor", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Não sofre penalidades por ferimentos e permanece consciente com 0 PVs, desmaiando ou morrendo somente em -5 PVs."}, "resistencia_magia": {"id": "resistencia_magia", "nome": "Resistência à Magia", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Cria uma aura que reduz efeitos de magias direcionadas ao personagem. 1D de resistência."}, {"nivel": 2, "custo": 2, "descricao": "Cria uma aura que reduz efeitos de magias direcionadas ao personagem. 2D de resistência."}, {"nivel": 3, "custo": 3, "descricao": "Cria uma aura que reduz efeitos de magias direcionadas ao personagem. 3D de resistência."}, {"nivel": 4, "custo": 4, "descricao": "Cria uma aura que reduz efeitos de magias direcionadas ao personagem. 4D de resistência."}, {"nivel": 5, "custo": 5, "descricao": "Cria uma aura que reduz efeitos de magias direcionadas ao personagem. 5D de resistência."}]}, "sabio": {"id": "sabio", "nome": "Sábio", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem possui automaticamente 90% em uma perícia específica (exceto combate). Limite de uma vez por personagem."}, "saude_ferro": {"id": "saude_ferro", "nome": "Saúde de Ferro", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Recupera 3 PVs a cada dois dias (em vez de 2) e possui imunidade natural a doenças comuns."}, "sedutor": {"id": "sedutor", "nome": "Sedutor", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Concede +25% em testes envolvendo sedução e exerce charme natural em membros do sexo oposto."}, "senso_direcao": {"id": "senso_direcao", "nome": "Senso de Direção", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Sempre se lembra perfeitamente de caminhos que já percorreu."}, {"nivel": 2, "custo": 2, "descricao": "Funciona de forma exímia mesmo em outros planos de existência (como Arcádia ou Spiritum)."}]}, "sentidos_aguçados": {"id": "sentidos_aguçados", "nome": "Sentidos Aguçados", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Reduz em um nível a dificuldade de testes de Percepção envolvendo um sentido escolhido (visão, audição, tato, olfato ou paladar). Pode ser comprado múltiplas vezes para sentidos diferentes."}, "sono_leve": {"id": "sono_leve", "nome": "Sono Leve", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "O personagem acorda facilmente com qualquer barulho ou agitação, evitando ser pego de surpresa."}, {"nivel": 2, "custo": 2, "descricao": "Sono reparador; necessita de apenas 4 horas de descanso (em vez de 8) para reaver todas as forças."}]}, "sortudo": {"id": "sortudo", "nome": "Sortudo", "tipo": "POSITIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 2, "descricao": "Uma vez por sessão de jogo, pode rolar novamente qualquer teste de dados que tenha falhado."}, {"nivel": 2, "custo": 3, "descricao": "Uma vez por sessão de jogo, pode declarar um acerto crítico automático antes de rolar o dado."}]}, "talento": {"id": "talento", "nome": "Talento", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Testes normais com uma Arte específica tornam-se Fáceis, e testes difíceis tornam-se Normais (não aplicável a combate)."}, "temperamento_calmo": {"id": "temperamento_calmo", "nome": "Temperamento Calmo", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Autocontrole extremo. Dobra o valor de testes relacionados a dissimulação ou controle emocional (WILL, CAR, Lábia, Intimidação)."}, "tiro_letal": {"id": "tiro_letal", "nome": "Tiro Letal", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Variante do Ataque Poderoso para arqueiros. Subtrai um valor do ataque à distância para somar ao dano (+1 de dano para cada 5% sacrificado)."}, "tiro_longo": {"id": "tiro_longo", "nome": "Tiro Longo", "tipo": "POSITIVO", "tem_niveis": false, "custo": 1, "descricao": "Aumenta o limite de alcance de tiros de arco em 50%."}, "vontade_de_ferro": {"id": "vontade_de_ferro", "nome": "Vontade de Ferro", "tipo": "POSITIVO", "tem_niveis": false, "custo": 2, "descricao": "Adiciona +25% em qualquer teste de resistência mental baseado em Força de Vontade (WILL)."}, "voz_de_comando": {"id": "voz_de_comando", "nome": "Voz de Comando", "tipo": "POSITIVO", "tem_niveis": false, "custo": 4, "descricao": "O personagem emite ordens que subordinados cumprem cegamente (exige teste de Liderança sem disputa de WILL contra os alvos)."}, "alergia": {"id": "alergia", "nome": "Alergia", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "O contato com a substância alérgica gera espirros incessantes e penalidades em ações físicas."}, "alcoolatra": {"id": "alcoolatra", "nome": "Alcoólatra", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Viciado em bebidas. Exige teste de WILL para evitar beber; se estiver bêbado, TODOS os testes tornam-se Difíceis."}, "arma_amuleto_maldito": {"id": "arma_amuleto_maldito", "nome": "Arma ou Amuleto Maldito", "tipo": "NEGATIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Item pequeno/médio com penalidade de -1 no dano e -10% em atq/def, ou gera pequenos infortúnios (atrair demônios menores)."}, {"nivel": 2, "custo": 2, "descricao": "Item grande com penalidade pesada de até -3 no dano e -30% em ataque/defesa."}]}, "cleptomaniaco": {"id": "cleptomaniaco", "nome": "Cleptomaníaco", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 2, "descricao": "O personagem sente a necessidade incontrolável e muitas vezes inconsciente de roubar algum objeto de todos os lugares que visita, independente do valor."}, "codigo_de_honra": {"id": "codigo_de_honra", "nome": "Código de Honra", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Segue rigidamente um código de conduta (ex: Cavalheiros, Combate, Caçador ou Heróis) e jamais pode desobedecê-lo, mesmo sob risco de vida."}, "compulsao": {"id": "compulsao", "nome": "Compulsão", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Necessidade incontrolável de repetir uma tarefa ou tique nervoso (como limpar a arma constantemente ou usar vícios de linguagem) sem perceber."}, "complexo_de_inferioridade": {"id": "complexo_de_inferioridade", "nome": "Complexo de Inferioridade", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Sente-se inferior a qualquer um. Exige um Teste Difícil de Força de Vontade (WILL) para aceitar desafios ou realizar ações heróicas. Atribui suas vitórias apenas à sorte."}, "coracao_mole": {"id": "coracao_mole", "nome": "Coração Mole", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Extremamente sentimental. Nunca recusa pedidos de ajuda e jamais mata ou fere gravemente um oponente, preferindo deixá-lo inconsciente ou render-se."}, "covarde": {"id": "covarde", "nome": "Covarde", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Evita situações de grande risco, tendendo a fugir ou se esconder. Só consegue deixar sua segurança de lado se passar em um Teste de Força de Vontade (WILL)."}, "curioso": {"id": "curioso", "nome": "Curioso", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "A curiosidade compele o personagem a investigar pistas misteriosas imediatamente, exigindo teste de WILL para resistir."}, "deficiente_fisico": {"id": "deficiente_fisico", "nome": "Deficiente Físico", "tipo": "NEGATIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Pequena: Cego de um olho, falta de uma mão ou quase surdo. Testes fáceis viram normais, e normais viram difíceis na área afetada."}, {"nivel": 2, "custo": 2, "descricao": "Média: Totalmente cego, falta de um braço, surdo ou anosmia. Todos os testes relacionados viram Difíceis."}, {"nivel": 3, "custo": 3, "descricao": "Grave: Paraplégico, surdo-mudo ou falta de ambos os braços. Impossibilitado de realizar ações físicas ligadas à perda."}]}, "dificuldade_fala": {"id": "dificuldade_fala", "nome": "Dificuldade de Fala", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Personagem gago ou de língua presa, dificultando gravemente a comunicação e o entendimento por outros."}, "distracao": {"id": "distracao", "nome": "Distração", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Dificuldade severa de concentração (testes de WILL para concentrar-se viram sempre Difíceis). Impede a compra de Concentração."}, "familia_mentor_desonrado": {"id": "familia_mentor_desonrado", "nome": "Família ou Mentor Desonrado", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Linhagem ou mentor cometeram crimes no passado. Sofre discriminação, desconfiança e tratamento frio da sociedade."}, "fanatico": {"id": "fanatico", "nome": "Fanático", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 2, "descricao": "A vida do personagem é cegamente guiada pela busca obsessiva de um objetivo específico, afetando todas as decisões cotidianas."}, "fanfarronice": {"id": "fanfarronice", "nome": "Fanfarronice", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem constantemente conta vantagens absurdas sobre si mesmo e assume feitos alheios. Age de forma arrogant e superior, o que frequentemente incomoda os outros ao seu redor."}, "fobia": {"id": "fobia", "name": "Fobia", "tipo": "NEGATIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Medo de algo específico. Próximo ao objeto, exige teste de WILL. Falha piora a dificuldade de todos os testes (Fácil vira Normal, Normal vira Difícil, Difícil vira Falha Automática). Falha crítica gera fuga imediata."}, {"nivel": 2, "custo": 2, "descricao": "Pavor indescritível e irracional. Próximo ao objeto, exige teste de WILL. Em caso de falha, foge imediatamente em pânico. Em caso de falha crítica, fica paralisado sem direito a ações por 3d6 rodadas."}]}, "furia": {"id": "furia", "nome": "Fúria", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 2, "descricao": "Ao sofrer mais de 5 pontos de dano num único ataque, deve passar em WILL ou entrar em fúria cega por 3d6 rodadas. Ataca aliados e inimigos indistintamente, ganhando +30% no acerto, +3 no dano e o benefício de Resistência à Dor."}, "galante": {"id": "galante", "nome": "Galante", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Fraqueza romântica crônica pelo sexo oposto. Exige teste de WILL para não tentar conquistar um amante em potencial."}, "ganancia": {"id": "ganancia", "nome": "Ganância", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Cobiça desmedida e inveja. O personagem faz qualquer coisa (roubos, traições, pactos) para conseguir mais riquezas."}, "gula": {"id": "gula", "nome": "Gula", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Apetite desproporcional; consome o dobro ou o triplo de uma pessoa comum e busca comer em momentos inusitados."}, "habitos_detestaveis": {"id": "habitos_detestaveis", "nome": "Hábitos Detestáveis", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Atos involuntários que causam nojo social (ex: cuspir no chão constantemente, negligência grave com banhos)."}, "inimigo": {"id": "inimigo", "nome": "Inimigo", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Um rival NPC consideravelmente mais forte quer a morte do personagem. Se derrotado, é substituído por outro pior. Pode ser comprado mais de uma vez."}, "intolerancia": {"id": "intolerancia", "nome": "Intolerância", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Incapacidade de tolerar uma circunstância (ver injustiças, fumaça). Interrompe tarefas na hora para tomar satisfações (teste de WILL para não perder a cabeça)."}, "ma_fama": {"id": "ma_fama", "nome": "Má Fama", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Decorrente de crimes, vilania ou atos infames cometidos pelo próprio personagem no passado."}, "mania": {"id": "mania", "nome": "Mania", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem tem um hábito ou modus operandi rígido (ex: colecionar algo ou frequentar um local específico) que se sente compelido a repetir pelo menos uma vez por semana."}, "mau_humor": {"id": "mau_humor", "nome": "Mau Humor", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Constantemente irritado, nervoso e ríspido nas interações sociais. Aumenta a dificuldade de todos os testes baseados em Carisma (CAR)."}, "megalomanico": {"id": "megalomanico", "nome": "Megalomaníaco", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Excesso massivo de confiança e ambição por power absoluto, julgando-se superior ou divino. Exige teste de WILL para não entrar em fúria se sua soberania for contestada."}, "odio": {"id": "odio", "nome": "Ódio", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Sente abominação por uma pessoa, raça, classe ou grupo específico. Exige teste de WILL ao encontrá-los; se falhar, a antipatia fica evidente e todos os testes sociais tornam-se Difíceis (ou Impossíveis, se já eram originalmente Difíceis)."}, "orgulhoso": {"id": "orgulhoso", "nome": "Orgulhoso", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Não tolera insultos, provocações ou conselhos. Exige teste de WILL para não se ressentir/atacar ao ser insultado, para não aceitar um desafio tolo que teste sua bravura, ou para não rejeitar completamente um bom conselho recebido."}, "pacifista": {"id": "pacifista", "name": "Pacifista", "tipo": "NEGATIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Misericordioso com oponentes. Sempre permite que sobrevivam e vivam após serem derrotados em combate."}, {"nivel": 2, "custo": 2, "descricao": "O personagem só aceita lutar se for a última alternativa possível, preferindo fugir ou contornar diplomaticamente a situação."}, {"nivel": 3, "custo": 3, "descricao": "O personagem jamais luta. Pode realizar testes de Defesa/Esquiva contra golpes de oponentes, mas em hipótese alguma efetuará um ataque."}]}, "perda_terrivel": {"id": "perda_terrivel", "nome": "Perda Terrível", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Perdeu tragicamente alguém muito amado e testemunhou ou encontrou os corpos. Exige teste de WILL sempre que a pessoa for mencionada; se falhar, fica catatônico por 3d6 rodadas."}, "restricao_a_magia": {"id": "restricao_a_magia", "name": "Restrição à Magia", "tipo": "NEGATIVO", "tem_niveis": true, "niveis": [{"nivel": 1, "custo": 1, "descricao": "Fica totalmente incapacitado de usar artes arcanas durante uma situação ou período incomum (ex: um mês específico, signo do zodíaco, quando chove ou neva)."}, {"nivel": 2, "custo": 2, "descricao": "O bloqueio místico ocorre durante uma situação ou período comum (ex: uma fase da lua ou uma estação do ano específica)."}, {"nivel": 3, "custo": 3, "descricao": "O bloqueio mágico ocorre de maneira frequente (ex: durante todo o período do dia ou durante toda a noite)."}]}, "sanguinario_ou_vulneravel": {"id": "sanguinario_ou_vampirico", "nome": "Sanguinário", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Uma vez em combate, o personagem luta até o fim sem misericórdia, rendição ou recuos. Prefere morrer a se entregar, e exige que um dos lados seja completamente destruído."}, "sono_pesado": {"id": "sono_pesado", "nome": "Sono Pesado", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Dorme profundamente e perde horários com facilidade. Ruídos dificilmente o acordam. Todos os testes baseados em Percepção (PER) para despertar tornam-se automaticamente Difíceis."}, "traumatizado": {"id": "traumatizado", "nome": "Traumatizado", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 2, "descricao": "Sofreu um severo trauma na infância. Qualquer menção aos fatos traumatizantes obriga um teste de WILL; se falhar, todos os testes do personagem tornam-se Difíceis pelos próximos 3d6 turnos."}, "timidez": {"id": "timidez", "nome": "Timidez", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Timidez extrema que prejudica interações sociais. Todos os testes baseados no atributo Carisma (CAR) tornam-se automaticamente Difíceis."}, "teimosia": {"id": "teimosia", "nome": "Teimosia", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "O personagem acredita cegamente que só ele está certo e não aceita opiniões alheias, forçando seu ponto de vista no grupo."}, "vontade_fraca": {"id": "vontade_fraca", "nome": "Vontade Fraca", "tipo": "NEGATIVO", "tem_niveis": false, "custo": 1, "descricao": "Suscetibilidade extrema à passividade e manipulação alheia. Impõe uma penalidade constante de -25% em qualquer teste mental baseado em WILL."}}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'pericias',
    'Perícias e Especializações',
    'Árvore de perícias, atributos-base, subgrupos e cálculos de ataque/defesa.',
    $JSON$[{"nome": "Animais", "atributo_base": "INT", "descricao": "Tratamento, adestramento, cuidados e conhecimentos gerais sobre criaturas e montarias.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Tratamento de Animais", "atributo_subgrupo": null}, {"nome": "Treinamento de Animais", "atributo_subgrupo": null}, {"nome": "Veterinária", "atributo_subgrupo": null}, {"nome": "Doma", "atributo_subgrupo": null}, {"nome": "Montaria", "atributo_subgrupo": "AGI"}], "tag": "Sobrevivência"}, {"nome": "Armadilhas", "atributo_base": "INT", "descricao": "Habilidade para projetar, desarmar, encontrar e armar armadilhas e mecanismos ocultos.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Armas Brancas", "atributo_base": "DEX", "descricao": "Perícia de combate corporal dividida individualmente por tipo de arma de corte ou impacto.", "requer_ataque_defesa": true, "subgrupos": [{"nome": "Espada Curta", "atributo_subgrupo": null}, {"nome": "Espada Longa", "atributo_subgrupo": null}, {"nome": "Bastão / Cajado", "atributo_subgrupo": null}, {"nome": "Machado de Combate", "atributo_subgrupo": null}, {"nome": "Maça / Martelo", "atributo_subgrupo": null}, {"nome": "Adaga / Faca", "atributo_subgrupo": null}, {"nome": "Lança", "atributo_subgrupo": null}, {"nome": "Alabarda / Foice", "atributo_subgrupo": null}], "tag": "Combate"}, {"nome": "Armas Brancas de Longo Alcance", "atributo_base": "DEX", "descricao": "Capacidade de disparar e mirar armas de arremesso mecânico ou tensão física.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Arco Curto", "atributo_subgrupo": null}, {"nome": "Arco Longo", "atributo_subgrupo": null}, {"nome": "Besta Leve", "atributo_subgrupo": null}, {"nome": "Besta Pesada", "atributo_subgrupo": null}, {"nome": "Funda", "atributo_subgrupo": null}, {"nome": "Arco Composto", "atributo_subgrupo": null}, {"nome": "Azagaia", "atributo_subgrupo": null}, {"nome": "Zarabatana", "atributo_subgrupo": null}], "tag": "Combate"}, {"nome": "Armeiro", "atributo_base": null, "descricao": "Habilidade técnica para forjar, consertar, modificar e avaliar armas e armaduras metálicas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ofício"}, {"nome": "Artes", "atributo_base": "INT", "descricao": "Habilidades que envolvem a teoria, história, crítica ou prática das expressões artísticas e performáticas.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Arquitetura", "atributo_subgrupo": null}, {"nome": "Atuação", "atributo_subgrupo": "CAR"}, {"nome": "Canto", "atributo_subgrupo": "CAR"}, {"nome": "Culinária (Canto)", "atributo_subgrupo": "PER"}, {"nome": "Dança", "atributo_subgrupo": "AGI"}, {"nome": "Desenho e Pintura", "atributo_subgrupo": "DEX"}, {"nome": "Escapismo", "atributo_subgrupo": "AGI"}, {"nome": "Escultura", "atributo_subgrupo": "DEX"}, {"nome": "Instrumentos Musicais", "atributo_subgrupo": "DEX"}, {"nome": "Joalheria", "atributo_subgrupo": "DEX"}, {"nome": "Prestidigitação", "atributo_subgrupo": "DEX"}], "tag": "Ofício"}, {"nome": "Artesanato", "atributo_base": "DEX", "descricao": "Permite criar peças decorativas de vários tipos de materiais. Seu valor inicial é igual a metade do valor que o personagem possui na perícia Artes correspondente.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Cerâmica", "atributo_subgrupo": null}, {"nome": "Escultura", "atributo_subgrupo": null}, {"nome": "Madeira", "atributo_subgrupo": null}, {"nome": "Pedra", "atributo_subgrupo": null}, {"nome": "Pintura", "atributo_subgrupo": null}, {"nome": "Gravuras", "atributo_subgrupo": null}], "tag": "Ofício"}, {"nome": "Artes Marciais", "atributo_base": "AGI", "descricao": "Estilo avançado focado em combate desarmado, permitindo manobras técnicas e bônus de dano.", "requer_ataque_defesa": true, "subgrupos": [], "tag": "Combate"}, {"nome": "Artífice", "atributo_base": null, "descricao": "Profissões técnicas medievais voltadas ao suporte urbano, rural e manufatura pesada.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Ferreiro", "atributo_subgrupo": null}, {"nome": "Pedreiro", "atributo_subgrupo": null}, {"nome": "Marceneiro", "atributo_subgrupo": null}, {"nome": "Coureiro", "atributo_subgrupo": null}, {"nome": "Mineiro", "atributo_subgrupo": null}, {"nome": "Carpinteiro", "atributo_subgrupo": null}, {"nome": "Costureiro", "atributo_subgrupo": null}, {"nome": "Sapateiro", "atributo_subgrupo": null}], "tag": "Ofício"}, {"nome": "Artilharia", "atributo_base": "INT", "descricao": "Conhecimento de cálculo e operação de armas de cerco em larga escala.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Catapulta", "atributo_subgrupo": null}, {"nome": "Balista", "atributo_subgrupo": null}, {"nome": "Trabuquete", "atributo_subgrupo": null}], "tag": "Combate"}, {"nome": "Avaliação de Objetos", "atributo_base": "PER", "descricao": "Habilidade de estimar o valor real, procedência e qualidade de tesouros, antiguidades e relíquias.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Briga", "atributo_base": "DEX", "descricao": "Combate desarmado instintivo (soco, chute, cabeçada) que todo personagem possui como base.", "requer_ataque_defesa": true, "subgrupos": [], "tag": "Combate"}, {"nome": "Caça", "atributo_base": "PER", "descricao": "Capacidade de capturar animais silvestres para subsistência, obter materiais brutos e evitar predadores.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Sobrevivência"}, {"nome": "Camuflagem", "atributo_base": "PER", "descricao": "Habilidade passiva de ocultar a si mesmo ou acampamentos inteiros utilizando recursos naturais and sombras.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Sobrevivência"}, {"nome": "Ciências", "atributo_base": "INT", "descricao": "Grupo de conhecimentos teóricos e acadêmicos detalhados relativos a determinado assunto, obtidos através de estudo e observação direta. Por ser uma perícia altamente técnica, seu valor inicial é zero.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Agricultura", "atributo_subgrupo": null}, {"nome": "Arqueologia", "atributo_subgrupo": null}, {"nome": "Astronomia", "atributo_subgrupo": null}, {"nome": "Botânica", "atributo_subgrupo": null}, {"nome": "Direito e Jurisprudência", "atributo_subgrupo": null}, {"nome": "Ecologia", "atributo_subgrupo": null}, {"nome": "Filosofia", "atributo_subgrupo": null}, {"nome": "Física", "atributo_subgrupo": null}, {"nome": "Geografia", "atributo_subgrupo": null}, {"nome": "Heráldica", "atributo_subgrupo": null}, {"nome": "Herbalismo", "atributo_subgrupo": null}, {"nome": "História", "atributo_subgrupo": null}, {"nome": "Literatura", "atributo_subgrupo": null}, {"nome": "Meteorologia", "atributo_subgrupo": null}, {"nome": "Teologia", "atributo_subgrupo": null}, {"nome": "Zoologia", "atributo_subgrupo": null}], "tag": "Conhecimento"}, {"nome": "Ciências Proibidas", "atributo_base": "INT", "descricao": "Conhecimentos ocultos, místicos ou perseguidos por autoridades e seitas religiosas.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Alquimia", "atributo_subgrupo": null}, {"nome": "Astrologia", "atributo_subgrupo": null}, {"nome": "Ocultismo", "atributo_subgrupo": null}, {"nome": "Rituais", "atributo_subgrupo": null}, {"nome": "Tarot", "atributo_subgrupo": null}, {"nome": "Teoria da Magia", "atributo_subgrupo": null}], "tag": "Magia"}, {"nome": "Concentração", "atributo_base": "WILL", "descricao": "Foco mental absoluto necessário para que conjuradores não percam feitiços ao sofrerem danos.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Magia"}, {"nome": "Condução", "atributo_base": "AGI", "descricao": "Perícia para guiar transportes tracionados por animais em terrenos difíceis ou sob combate.", "requer_ataque_defesa": false, "subgrupos": ["Carroça / Charrete", "Carruagem de Viagem", "Biga de Guerra"], "tag": "Sobrevivência"}, {"nome": "Conhecimentos", "atributo_base": "INT", "descricao": "Sabedoria prática e folclórica regional sobre elementos perigosos ou históricos do cenário.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Anões", "atributo_subgrupo": null}, {"nome": "Dragões", "atributo_subgrupo": null}, {"nome": "Elfos", "atributo_subgrupo": null}, {"nome": "Goblinóides", "atributo_subgrupo": null}, {"nome": "Halflings", "atributo_subgrupo": null}, {"nome": "Mortos-vivos", "atributo_subgrupo": null}, {"nome": "Vampiros", "atributo_subgrupo": null}, {"nome": "Zumbis", "atributo_subgrupo": null}], "tag": "Conhecimento"}, {"nome": "Disfarce", "atributo_base": "INT", "descricao": "Alteração da aparência visual e comportamento com roupas e trejeitos para se passar por terceiros.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Escapismo", "atributo_base": "AGI", "descricao": "Capacidade de contorcer o próprio corpo para se livrar de nós, algemas, amarras ou jaulas apertadas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Escudo", "atributo_base": "DEX", "descricao": "Uso defensivo de proteções de braço para bloquear e desviar ataques direcionados.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Combate"}, {"nome": "Escutar", "atributo_base": "PER", "descricao": "Percepção auditiva aguçada para detectar passos furtivos, sussurros à distância ou barulhos mecânicos ocultos.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Esportes", "atributo_base": "AGI", "descricao": "Conjunto de modalidades atléticas e capacidades físicas que envolvem coordenação motora, força, mobilidade e técnicas de deslocamento ou combate indireto.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Acrobacia", "atributo_subgrupo": "AGI"}, {"nome": "Arremesso", "atributo_subgrupo": "DEX"}, {"nome": "Escalada", "atributo_subgrupo": "FOR"}, {"nome": "Natação", "atributo_subgrupo": "AGI"}, {"nome": "Salto", "atributo_subgrupo": "AGI"}], "tag": "Sobrevivência"}, {"nome": "Esquiva", "atributo_base": "AGI", "descricao": "Capacidade de reação física para sair do caminho de projéteis ou golpes corporais sem usar escudos.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Clero", "atributo_subgrupo": null}, {"nome": "Comercial", "atributo_subgrupo": null}, {"nome": "Diplomacia", "atributo_subgrupo": null}, {"nome": "Mercado Negro", "atributo_subgrupo": null}, {"nome": "Nobreza", "atributo_subgrupo": null}, {"nome": "Submundo", "atributo_subgrupo": null}], "tag": "Combate"}, {"nome": "Etiqueta", "atributo_base": "CAR", "descricao": "Conhecimento das normas de comportamento social exigidas em cortes reais e alta nobreza.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Conhecimento"}, {"nome": "Explosivos", "atributo_base": "INT", "descricao": "Habilidade técnica em armar, desarmar, manusear e calcular o posicionamento estratégico de compostos explosivos para demolições seguras.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Furtar", "atributo_base": "DEX", "descricao": "Prestidigitação e agilidade manual para trombar e pegar bolsas de moedas ou trapacear com dados.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Furtividade", "atributo_base": "AGI", "descricao": "Capacidade de se deslocar de maneira totalmente silenciosa sem produzir ruídos de passos ou de armadura.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Falsificação", "atributo_base": "INT", "descricao": "Técnica usada para criar cópias convincentes de cartas, documentos, obras de arte e demais objetos, exigindo um valor mínimo de 30% em perícias correlatas para sua execução eficiente.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Documentos", "atributo_subgrupo": null}, {"nome": "Esculturas", "atributo_subgrupo": null}, {"nome": "Joalheria", "atributo_subgrupo": null}, {"nome": "Pinturas", "atributo_subgrupo": null}], "tag": "Ladinagem"}, {"nome": "Idiomas", "atributo_base": "INT", "descricao": "Capacidade de compreender, falar, ler e escrever diferentes línguas. Personagens começam nativamente com 30% em seu idioma natal.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Abissal", "atributo_subgrupo": null}, {"nome": "Aquan", "atributo_subgrupo": null}, {"nome": "Celestial", "atributo_subgrupo": null}, {"nome": "Comum", "atributo_subgrupo": null}, {"nome": "Dracônico", "atributo_subgrupo": null}, {"nome": "Druídico", "atributo_subgrupo": null}, {"nome": "Anões", "atributo_subgrupo": null}, {"nome": "Élfico", "atributo_subgrupo": null}, {"nome": "Gnomo", "atributo_subgrupo": null}, {"nome": "Goblin", "atributo_subgrupo": null}, {"nome": "Halfling", "atributo_subgrupo": null}, {"nome": "Orc", "atributo_subgrupo": null}, {"nome": "Silvestre", "atributo_subgrupo": null}, {"nome": "Subterrânea", "atributo_subgrupo": null}], "tag": "Conhecimento"}, {"nome": "Jogos", "atributo_base": "INT", "descricao": "Permite ao personagem conhecer, operar e competir em diferentes jogos de azar, estratégia ou lógica que não chegam a ser considerados esportes atléticos.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Cartas", "atributo_subgrupo": "PER"}, {"nome": "Dados", "atributo_subgrupo": "DEX"}, {"nome": "Tabuleiro", "atributo_subgrupo": "INT"}, {"nome": "Adivinhas", "atributo_subgrupo": "INT"}], "tag": "Ladinagem"}, {"nome": "Manipulação", "atributo_base": "CAR", "descricao": "Habilidade de obter favores, persuadir, extrair informações ou coagir outras pessoas através de técnicas sociais sutis ou impositivas.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Empatia", "atributo_subgrupo": "CAR"}, {"nome": "Impressionar", "atributo_subgrupo": "CAR"}, {"nome": "Interrogatório", "atributo_subgrupo": "INT"}, {"nome": "Intimidação", "atributo_subgrupo": "WILL"}, {"nome": "Lábia", "atributo_subgrupo": "CAR"}, {"nome": "Liderança", "atributo_subgrupo": "CAR"}, {"nome": "Manha", "atributo_subgrupo": "CAR"}, {"nome": "Sedução", "atributo_subgrupo": "CAR"}, {"nome": "Tortura", "atributo_subgrupo": "INT"}], "tag": "Conhecimento"}, {"nome": "Manobras de Combate", "atributo_base": "DEX", "descricao": "Caso excepcional no sistema. Não são testadas individualmente nem possuem valor limitante; representam técnicas de combate destravadas permanentemente por um custo fixo em pontos de perícia.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Desarme", "atributo_subgrupo": null}, {"nome": "Luta às Cegas", "atributo_subgrupo": null}, {"nome": "Luta com Duas Armas", "atributo_subgrupo": null}, {"nome": "Manobras para Impressionar", "atributo_subgrupo": null}, {"nome": "Mira", "atributo_subgrupo": null}, {"nome": "Refem", "atributo_subgrupo": null}], "tag": "Combate"}, {"nome": "Manuseio de Fechaduras", "atributo_base": "DEX", "descricao": "Capacidade tátil de manipular engrenagens e destrancar travas internas usando gazuas de ladino.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Mineração", "atributo_base": "INT", "descricao": "Dá os conhecimentos necessários para obter minérios ou pedras preciosas, bem como construir uma mina com segurança sem que ocorram desabamentos.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Cristais", "atributo_subgrupo": null}, {"nome": "Gemas", "atributo_subgrupo": null}, {"nome": "Metais", "atributo_subgrupo": null}], "tag": "Ofício"}, {"nome": "Navegação", "atributo_base": "INT", "descricao": "Conhecimento necessário para conduzir veículos ou embarcações em alto mar e oceanos, além de permitir a interpretação de mapas marítimos.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Marítima", "atributo_subgrupo": null}, {"nome": "Fluvial", "atributo_subgrupo": null}, {"nome": "Astronômica", "atributo_subgrupo": null}], "tag": "Conhecimento"}, {"nome": "Negociação", "atributo_base": "CAR", "descricao": "Permite ao personagem mover-se no mundo das finanças, pechinchar preços e gerenciar burocracias ou transações comerciais.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Barganha", "atributo_subgrupo": "CAR"}, {"nome": "Burocracia", "atributo_subgrupo": "INT"}, {"nome": "Contabilidade", "atributo_subgrupo": "INT"}], "tag": "Conhecimento"}, {"nome": "Pesquisa / Investigação", "atributo_base": "PER", "descricao": "Raciocínio dedutivo para encontrar padrões ocultos em cenas de crimes ou vasculhar bibliotecas antigas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Conhecimento"}, {"nome": "Primeiros Socorros", "atributo_base": "INT", "descricao": "Tratamentos médicos de emergência no campo de batalha para parar sangramentos e estabilizar aliados caídos.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Sobrevivência"}, {"nome": "Procura", "atributo_base": "PER", "descricao": "Investigação ativa e minuciosa de ambientes fechados buscando salas secretas ou paredes falsas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Rastreio", "atributo_base": "PER", "descricao": "Capacidade de analisar solo, galhos quebrados e pegadas para perseguir alvos em ambientes abertos.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Sobrevivência"}, {"nome": "Sobrevivência", "atributo_base": "PER", "descricao": "Habilidade vital de se manter vivo, encontrar água potável e abrigo em biomas extremos.", "requer_ataque_defesa": false, "subgrupos": [{"nome": "Florestas", "atributo_subgrupo": null}, {"nome": "Geleiras", "atributo_subgrupo": null}, {"nome": "Montanhas e Cavernas", "atributo_subgrupo": null}, {"nome": "Selvas", "atributo_subgrupo": null}, {"nome": "Planícies", "atributo_subgrupo": null}, {"nome": "Desertos", "atributo_subgrupo": null}, {"nome": "Pântanos", "atributo_subgrupo": null}], "tag": "Sobrevivência"}, {"nome": "Subterfúgio", "atributo_base": "PER", "descricao": "Comportamento furtivo no cotidiano usado para agir de forma suspeita sem despertar a desconfiança de guardas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}, {"nome": "Venefício", "atributo_base": "INT", "descricao": "Estudo de substâncias perigosas usado para extrair venenos, identificar toxinas e aplicá-las em armas.", "requer_ataque_defesa": false, "subgrupos": [], "tag": "Ladinagem"}]$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'itens',
    'Armas, Armaduras e Equipamentos',
    'Tabela de equipamentos, dano, IP, peso e preços do sistema Daemon.',
    $JSON$[{"item": "Alfinete, caixa com 12", "preco": "600", "categoria": "roupa"}, {"item": "Bainha, para espadas", "preco": "40", "categoria": "roupa"}, {"item": "Bainha, para faca", "preco": "3", "categoria": "roupa"}, {"item": "Botas Comuns", "preco": "9", "categoria": "roupa"}, {"item": "Botas Para Cavalgar", "preco": "25", "categoria": "roupa"}, {"item": "Broche Simples", "preco": "300", "categoria": "roupa"}, {"item": "Calças, tecido comum", "preco": "3", "categoria": "roupa"}, {"item": "Calças, tecido fino", "preco": "50", "categoria": "roupa"}, {"item": "Camisa Tecido Comum", "preco": "2", "categoria": "roupa"}, {"item": "Capa, Luxuosa", "preco": "200", "categoria": "roupa"}, {"item": "Capa, Tecido fino", "preco": "7", "categoria": "roupa"}, {"item": "Cinto", "preco": "3", "categoria": "roupa"}, {"item": "Cinturão", "preco": "30", "categoria": "roupa"}, {"item": "Colete de Couro", "preco": "150", "categoria": "roupa"}, {"item": "Faixas para cintura", "preco": "5", "categoria": "roupa"}, {"item": "Gibão de Seda Luxuoso", "preco": "300", "categoria": "roupa"}, {"item": "Gorro, chapéu", "preco": "1", "categoria": "roupa"}, {"item": "Linho, 1kg (0,1m²)", "preco": "80", "categoria": "roupa"}, {"item": "Luvas de Couro", "preco": "120", "categoria": "roupa"}, {"item": "Manto/Robe comum", "preco": "8", "categoria": "roupa"}, {"item": "Manto/Robe luxuoso", "preco": "120 a 600", "categoria": "roupa"}, {"item": "Roupa Básica, Comum", "preco": "3", "categoria": "roupa"}, {"item": "Roupa Básica, Luxuosa", "preco": "100", "categoria": "roupa"}, {"item": "Roupa Básica, monge", "preco": "50", "categoria": "roupa"}, {"item": "Roupa pesada, comum", "preco": "80", "categoria": "roupa"}, {"item": "Roupa, nobreza", "preco": "7.500", "categoria": "roupa"}, {"item": "Roupas de Clérigos/sacerdotes", "preco": "50", "categoria": "roupa"}, {"item": "Roupas para viagem", "preco": "10", "categoria": "roupa"}, {"item": "Sandálias", "preco": "5", "categoria": "roupa"}, {"item": "Sapatos", "preco": "10", "categoria": "roupa"}, {"item": "Seda, 1kg (0,2m²)", "preco": "400", "categoria": "roupa"}, {"item": "Sobretudo", "preco": "60", "categoria": "roupa"}, {"item": "Tecido Comum, 10m²", "preco": "5", "categoria": "roupa"}, {"item": "Tecido Fino, 10m²", "preco": "55", "categoria": "roupa"}, {"item": "Tecido Suntuoso, 10m²", "preco": "120", "categoria": "roupa"}, {"item": "Túnica", "preco": "7", "categoria": "roupa"}, {"item": "Vestido Simples", "preco": "10", "categoria": "roupa"}, {"item": "Açúcar mascavo, 500g", "preco": "100", "categoria": "comida_bebida"}, {"item": "Alho, 1kg", "preco": "300", "categoria": "comida_bebida"}, {"item": "Aquavitae, dose", "preco": "5", "categoria": "comida_bebida"}, {"item": "Arenque salgado, centena", "preco": "100", "categoria": "comida_bebida"}, {"item": "Arroz, 500g", "preco": "20", "categoria": "comida_bebida"}, {"item": "Banquete, pessoa", "preco": "100", "categoria": "comida_bebida"}, {"item": "Bumboo (drinque), dose", "preco": "10", "categoria": "comida_bebida"}, {"item": "Canela, 1kg", "preco": "20", "categoria": "comida_bebida"}, {"item": "Carne, 1 refeição", "preco": "10", "categoria": "comida_bebida"}, {"item": "Cerveja simples, caneca", "preco": "1", "categoria": "comida_bebida"}, {"item": "Cerveja, Barril", "preco": "19", "categoria": "comida_bebida"}, {"item": "Cidra, barril", "preco": "70", "categoria": "comida_bebida"}, {"item": "Ervas, 500g", "preco": "1", "categoria": "comida_bebida"}, {"item": "Especiarias exóticas, 500g", "preco": "500", "categoria": "comida_bebida"}, {"item": "Especiarias incomuns, 500g", "preco": "100", "categoria": "comida_bebida"}, {"item": "Especiarias raras, 500g", "preco": "200", "categoria": "comida_bebida"}, {"item": "Farinha, 1kg", "preco": "4", "categoria": "comida_bebida"}, {"item": "Figos, 500g", "preco": "3", "categoria": "comida_bebida"}, {"item": "Folhas de Chá, 1kg", "preco": "4", "categoria": "comida_bebida"}, {"item": "Gloom", "preco": "10", "categoria": "comida_bebida"}, {"item": "Grog, 1 dose", "preco": "1", "categoria": "comida_bebida"}, {"item": "Manteiga, 500g", "preco": "20", "categoria": "comida_bebida"}, {"item": "Mel, 1kg", "preco": "50", "categoria": "comida_bebida"}, {"item": "Milho, 1kg", "preco": "2", "categoria": "comida_bebida"}, {"item": "Nozes, 500g", "preco": "100", "categoria": "comida_bebida"}, {"item": "Ovos, meia dúzia", "preco": "1", "categoria": "comida_bebida"}, {"item": "Pão", "preco": "5", "categoria": "comida_bebida"}, {"item": "Peixe salmoura, barril", "preco": "30", "categoria": "comida_bebida"}, {"item": "Pimenta, 1kg", "preco": "40", "categoria": "comida_bebida"}, {"item": "Pipa de Cidra", "preco": "80", "categoria": "comida_bebida"}, {"item": "Pipa de Vinho, bom", "preco": "200", "categoria": "comida_bebida"}, {"item": "Provisões desidratadas, semana", "preco": "100", "categoria": "comida_bebida"}, {"item": "Queijo", "preco": "40", "categoria": "comida_bebida"}, {"item": "Ração Comum, semana", "preco": "11", "categoria": "comida_bebida"}, {"item": "Ração Concentrada, semana", "preco": "50", "categoria": "comida_bebida"}, {"item": "Refeição de Estalagem, boa", "preco": "5", "categoria": "comida_bebida"}, {"item": "Refeição de Estalagem, comum", "preco": "3", "categoria": "comida_bebida"}, {"item": "Refeição de Estalagem, simples", "preco": "1", "categoria": "comida_bebida"}, {"item": "Rum, 1 dose", "preco": "5", "categoria": "comida_bebida"}, {"item": "Rumfustian (drinque), dose", "preco": "15", "categoria": "comida_bebida"}, {"item": "Sal, 500g", "preco": "100", "categoria": "comida_bebida"}, {"item": "Sopa", "preco": "5", "categoria": "comida_bebida"}, {"item": "Tabaco, 1kg", "preco": "10", "categoria": "comida_bebida"}, {"item": "Uvas Passas, 500g", "preco": "20", "categoria": "comida_bebida"}, {"item": "Verduras Frescas", "preco": "1", "categoria": "comida_bebida"}, {"item": "Vinho comum, jarro", "preco": "2", "categoria": "comida_bebida"}, {"item": "Vinho fino/élfico, jarra", "preco": "120", "categoria": "comida_bebida"}, {"item": "Vinho, barril", "preco": "150", "categoria": "comida_bebida"}, {"item": "Poção de Cura Pequena", "preco": "50", "categoria": "alquimia_pocoes", "descricao": "Recupera 1d6 Pontos de Vida (PV) imediatamente ao ser consumida."}, {"item": "Poção de Cura Média", "preco": "150", "categoria": "alquimia_pocoes", "descricao": "Recupera 2d6+2 Pontos de Vida (PV) imediatamente ao ser consumida."}, {"item": "Poção de Cura Grande", "preco": "400", "categoria": "alquimia_pocoes", "descricao": "Recupera 4d6+4 Pontos de Vida (PV) imediatamente ao ser consumida."}, {"item": "Poção de Mana Pequena", "preco": "80", "categoria": "alquimia_pocoes", "descricao": "Recupera 1d6 Pontos de Magia (PM) imediatamente ao ser consumida."}, {"item": "Poção de Mana Média", "preco": "240", "categoria": "alquimia_pocoes", "descricao": "Recupera 2d6+2 Pontos de Magia (PM) imediatamente ao ser consumida."}, {"item": "Poção de Mana Grande", "preco": "600", "categoria": "alquimia_pocoes", "descricao": "Recupera 4d6+4 Pontos de Magia (PM) imediatamente ao ser consumida."}, {"item": "Antídoto Alquímico Geral", "preco": "100", "categoria": "alquimia_pocoes", "descricao": "Anula e neutraliza os efeitos de venenos comuns no organismo do alvo."}, {"item": "Fogo Alquímico", "preco": "120", "categoria": "alquimia_pocoes", "descricao": "Frasco arremessável. Causa 1d6 de dano por fogo na rodada de impacto e continua queimando pelo mesmo valor por rodada até ser apagado."}, {"item": "Bomba de Fumaça", "preco": "60", "categoria": "alquimia_pocoes", "descricao": "Frasco arremessável. Cria uma cortina densa que ofusca totalmente a visão em uma área curta por 3 rodadas."}, {"item": "Sais de Estimulação", "preco": "30", "categoria": "alquimia_pocoes", "descricao": "Dose única. Acorda e estabiliza instantaneamente personagens que caíram desmaiados com exatamente 0 PV."}, {"item": "Gordura de Deslize", "preco": "45", "categoria": "alquimia_pocoes", "descricao": "Frasco de óleo altamente escorregadio. Quando aplicado em armaduras, concede um modificador de +10% em testes da perícia Escape por 1 hora."}, {"item": "Barcaça", "preco": "5.000", "categoria": "transporte"}, {"item": "Barco costeiro", "preco": "30.000", "categoria": "transporte"}, {"item": "Barco de pesca, pequeno", "preco": "1.000", "categoria": "transporte"}, {"item": "Barco de rio", "preco": "6.000", "categoria": "transporte"}, {"item": "Biga de Guerra", "preco": "5.000", "categoria": "transporte"}, {"item": "Biga de passeio", "preco": "2.000", "categoria": "transporte"}, {"item": "Canoa comum", "preco": "300", "categoria": "transporte"}, {"item": "Canoa, de guerra", "preco": "500", "categoria": "transporte"}, {"item": "Caravela", "preco": "300.000", "categoria": "transporte"}, {"item": "Cargueiro", "preco": "700.000", "categoria": "transporte"}, {"item": "Carroça comum", "preco": "1.750", "categoria": "transporte"}, {"item": "Carruagem", "preco": "1.500", "categoria": "transporte"}, {"item": "Carruagem, luxuosa", "preco": "3.000", "categoria": "transporte"}, {"item": "Charrete", "preco": "50", "categoria": "transporte"}, {"item": "Coche, ornamentado", "preco": "70.000", "categoria": "transporte"}, {"item": "Curragh", "preco": "5.000", "categoria": "transporte"}, {"item": "Fragata", "preco": "450.000", "categoria": "transporte"}, {"item": "Galeão", "preco": "750.000", "categoria": "transporte"}, {"item": "Galeote, navio de guerra viking", "preco": "100.000", "categoria": "transporte"}, {"item": "Galera", "preco": "250.000", "categoria": "transporte"}, {"item": "Junco de guerra", "preco": "800.000", "categoria": "transporte"}, {"item": "Junco mercante", "preco": "500.000", "categoria": "transporte"}, {"item": "Junco pesqueiro", "preco": "160.000", "categoria": "transporte"}, {"item": "Knarr, navio pequeno", "preco": "30.000", "categoria": "transporte"}, {"item": "Liteira", "preco": "1.000", "categoria": "transporte"}, {"item": "Longship", "preco": "750.000", "categoria": "transporte"}, {"item": "Navio Brig", "preco": "250.000", "categoria": "transporte"}, {"item": "Navio Carrak", "preco": "500.000", "categoria": "transporte"}, {"item": "Navio Clipper", "preco": "1.000.000", "categoria": "transporte"}, {"item": "Navio Cog", "preco": "900.000", "categoria": "transporte"}, {"item": "Navio de cabotagem, costeiro", "preco": "50.000", "categoria": "transporte"}, {"item": "Navio de Corveta", "preco": "450.000", "categoria": "transporte"}, {"item": "Navio Drakkar", "preco": "250.000", "categoria": "transporte"}, {"item": "Navio Dromond", "preco": "200.000", "categoria": "transporte"}, {"item": "Navio Escuna", "preco": "70.000", "categoria": "transporte"}, {"item": "Navio Lorca", "preco": "430.000", "categoria": "transporte"}, {"item": "Navio Quadrirreme", "preco": "250.000", "categoria": "transporte"}, {"item": "Navio Sloop", "preco": "250.000", "categoria": "transporte"}, {"item": "Navio Trirreme", "preco": "200.000", "categoria": "transporte"}, {"item": "Navio Xebec", "preco": "170.000", "categoria": "transporte"}, {"item": "Remo, comum", "preco": "20", "categoria": "transporte"}, {"item": "Remo, de galera", "preco": "100", "categoria": "transporte"}, {"item": "Trenó", "preco": "200", "categoria": "transporte"}, {"item": "Vela, Velame", "preco": "200", "categoria": "transporte"}, {"item": "Ave canora", "preco": "1", "categoria": "animais"}, {"item": "Bode", "preco": "10", "categoria": "animais"}, {"item": "Boi", "preco": "160", "categoria": "animais"}, {"item": "Camelo", "preco": "500", "categoria": "animais"}, {"item": "Cão de caça", "preco": "170", "categoria": "animais"}, {"item": "Cão de guarda", "preco": "250", "categoria": "animais"}, {"item": "Cão de guerra", "preco": "200", "categoria": "animais"}, {"item": "Cão de montaria", "preco": "1.500", "categoria": "animais"}, {"item": "Carneiro", "preco": "40", "categoria": "animais"}, {"item": "Cavalo de carga", "preco": "2.000", "categoria": "animais"}, {"item": "Cavalo de guerra, leve", "preco": "1.500", "categoria": "animais"}, {"item": "Cavalo de Guerra, médio", "preco": "2.250", "categoria": "animais"}, {"item": "Cavalo de Guerra, pesado", "preco": "4.000", "categoria": "animais"}, {"item": "Cavalo de montaria", "preco": "750", "categoria": "animais"}, {"item": "Cisne", "preco": "5", "categoria": "animais"}, {"item": "Elefante", "preco": "2.000", "categoria": "animais"}, {"item": "Elefante de guerra", "preco": "5.000", "categoria": "animais"}, {"item": "Falcão de caça, adestrado", "preco": "10.000", "categoria": "animais"}, {"item": "Felinos para caça", "preco": "50.000", "categoria": "animais"}, {"item": "Frango", "preco": "0,3", "categoria": "animais"}, {"item": "Galinha d'angola", "preco": "0,2", "categoria": "animais"}, {"item": "Ganso", "preco": "0,5", "categoria": "animais"}, {"item": "Gato", "preco": "1", "categoria": "animais"}, {"item": "Javali", "preco": "100", "categoria": "animais"}, {"item": "Mula, Asno, Jumento", "preco": "30", "categoria": "animais"}, {"item": "Novilho", "preco": "50", "categoria": "animais"}, {"item": "Ovelha", "preco": "20", "categoria": "animais"}, {"item": "Pavão", "preco": "5", "categoria": "animais"}, {"item": "Perdiz", "preco": "5", "categoria": "animais"}, {"item": "Pombo", "preco": "1", "categoria": "animais"}, {"item": "Pombo correio", "preco": "1.000", "categoria": "animais"}, {"item": "Pônei", "preco": "300", "categoria": "animais"}, {"item": "Pônei de Guerra", "preco": "1.000", "categoria": "animais"}, {"item": "Porco", "preco": "300", "categoria": "animais"}, {"item": "Touro", "preco": "200", "categoria": "animais"}, {"item": "Vaca", "preco": "100", "categoria": "animais"}, {"item": "Açoite", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Adaga de Prata", "dano": "1d3", "penalidade": "-3", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Adaga de Soco", "dano": "1d3+1", "penalidade": "-1", "alcance": null, "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Adaga Kukri", "dano": "1d3+1", "penalidade": "-3", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Adaga ou Punhal", "dano": "1d3", "penalidade": "-2", "alcance": "15-30", "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Alabarda", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Arcabuz", "dano": "2d6", "penalidade": "-22", "alcance": "80-160", "preco": "5000", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Pesada"}, {"item": "Arco Curto", "dano": "1d6", "penalidade": "-10", "alcance": "40-100", "preco": "300", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Curto"}, {"item": "Arco Curto Composto", "dano": "1d6", "penalidade": "-9", "alcance": "50-120", "preco": "750", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Composto"}, {"item": "Arco Curto Composto, reforçado", "dano": null, "penalidade": null, "alcance": null, "preco": "1500", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Composto"}, {"item": "Arco Longo", "dano": "1d6+2", "penalidade": "-9", "alcance": "80-200", "preco": "750", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Longo"}, {"item": "Arco Longo Composto", "dano": "1d10", "penalidade": "-10", "alcance": "90-220", "preco": "1000", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Composto"}, {"item": "Arco Longo Composto, reforçado", "dano": null, "penalidade": null, "alcance": null, "preco": "2000", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Arco Composto"}, {"item": "Arpão", "dano": "1d6", "penalidade": "-5", "alcance": "20-40", "preco": "150", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Arpão de Pesca", "dano": "1d6", "penalidade": "-5", "alcance": "30-60", "preco": "5", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Azagaia", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "10", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Bardiche", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "70", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Bastão", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "1", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Bastão / Cajado"}, {"item": "Bec de Corbin", "dano": "1d6+2", "penalidade": "-8", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Besta de Mão", "dano": "1d6", "penalidade": "-6", "alcance": "20-40", "preco": "1000", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Leve"}, {"item": "Besta de Repetição", "dano": "1d6*5", "penalidade": "-15", "alcance": "20-40", "preco": "2500", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Pesada"}, {"item": "Besta Leve", "dano": "1d6+2", "penalidade": "-8", "alcance": "40-60", "preco": "350", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Leve"}, {"item": "Besta Pesada", "dano": "1d10", "penalidade": "-13", "alcance": "50-80", "preco": "500", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Pesada"}, {"item": "Bidente", "dano": "1d3+2", "penalidade": "-5", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Bill-Guisarme", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "70", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Boleadeira", "dano": null, "penalidade": "-8", "alcance": "15-30", "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Bordão", "dano": "1d3", "penalidade": "-3", "alcance": null, "preco": null, "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Bastão / Cajado"}, {"item": "Cajado Funda", "dano": "1d6-1d3+1", "penalidade": "-5", "alcance": "15-30", "preco": "2", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Funda"}, {"item": "Chakran", "dano": "1d6+2", "penalidade": "-4", "alcance": "30-80", "preco": "150", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Chicote", "dano": "1d3+1", "penalidade": "-14", "alcance": "7m", "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Cimitarra", "dano": "1d6+1", "penalidade": "-4", "alcance": null, "preco": "150", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Clava", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": null, "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Clava Grande", "dano": "1d6", "penalidade": "-4", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Claymore", "dano": "1d6", "penalidade": "-5", "alcance": null, "preco": "250", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Corrente com Cravos", "dano": "1d6+2", "penalidade": "-10", "alcance": "7m", "preco": "250", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Dardo", "dano": "1d3", "penalidade": "-2", "alcance": "6-20", "preco": "5", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Dardo de Zarabatana, Agulha", "dano": null, "penalidade": null, "alcance": null, "preco": "2", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Dardo Zarabatana, farpado", "dano": null, "penalidade": null, "alcance": null, "preco": "1", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Espada Bastarda", "dano": "1d10", "penalidade": "-6", "alcance": null, "preco": "350", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Espada Borboleta", "dano": "1d3+1*2", "penalidade": "-3", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Curta"}, {"item": "Espada Curta", "dano": "1d6", "penalidade": "-4", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Curta"}, {"item": "Espada de duas lâminas", "dano": "1d10", "penalidade": "-5", "alcance": null, "preco": "1000", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Espada de duas mãos", "dano": "2d6", "penalidade": "-9", "alcance": null, "preco": "500", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Espada de Treino", "dano": "1d3", "penalidade": "-3", "alcance": null, "preco": "15", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Curta"}, {"item": "Espada Larga", "dano": "1d10", "penalidade": "-5", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Espada Longa", "dano": "1d10+1", "penalidade": "-5", "alcance": null, "preco": "150", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Espada Montante", "dano": "2d6+2", "penalidade": "-12", "alcance": null, "preco": "600", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Faca", "dano": "1d3+1", "penalidade": "-2", "alcance": "15-30", "preco": "5", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Falcione", "dano": "1d6+2", "penalidade": "-7", "alcance": null, "preco": "750", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Fauchard", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Fauchard Gancho", "dano": "1d10", "penalidade": "-8", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Flecha, Virote ou Bala de Prata (10)", "dano": null, "penalidade": null, "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Flecha, Virote ou bala, obra prima (10)", "dano": null, "penalidade": null, "alcance": null, "preco": "70", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Flechas de Caça (20)", "dano": null, "penalidade": null, "alcance": null, "preco": "2", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Flechas de Guerra (20)", "dano": null, "penalidade": null, "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Foice Curta", "dano": "1d6", "penalidade": "-4", "alcance": null, "preco": "60", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Foice Longa", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "180", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Funda", "dano": "1d3", "penalidade": "-4", "alcance": null, "preco": null, "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Funda"}, {"item": "Glaive", "dano": "1d10", "penalidade": "-6", "alcance": null, "preco": "60", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Glaive Guisarme", "dano": "1d10+1", "penalidade": "-7", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Guisarme", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "90", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Guisarme Voulge", "dano": "1d10", "penalidade": "-8", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Javelin", "dano": "1d6", "penalidade": "-3", "alcance": "20-40", "preco": "5", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Kama", "dano": "1d6", "penalidade": "-2", "alcance": null, "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Katana", "dano": "2d6+2", "penalidade": "-3", "alcance": null, "preco": "4000", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Khopesh", "dano": "1d6+2", "penalidade": "-2", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Lança Curta", "dano": "1d6", "penalidade": "-7", "alcance": "15-30", "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Lança de Torneio", "dano": "1d6", "penalidade": "-5", "alcance": null, "preco": "200", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Lança Longa", "dano": "1d6+2", "penalidade": "-9", "alcance": "20-40", "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Lança Montada Leve", "dano": "1d6", "penalidade": "-8", "alcance": null, "preco": "60", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Lança Montada Média", "dano": "1d6+2", "penalidade": "-10", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Lança Montada Pesada", "dano": "1d10", "penalidade": "-15", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Maça Estrela", "dano": "1d6+2", "penalidade": "-5", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Maça Leve/ Cavalaria", "dano": "1d6", "penalidade": "-5", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Maça Pesada", "dano": "1d10", "penalidade": "-7", "alcance": null, "preco": "120", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Machadinha", "dano": "1d6", "penalidade": "-4", "alcance": null, "preco": "60", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Machado de Arremesso", "dano": "1d6", "penalidade": "-6", "alcance": "15-30", "preco": "80", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Machado de Combate", "dano": "2d6", "penalidade": "-8", "alcance": null, "preco": "300", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Machado de Guerra", "dano": "2d6+2", "penalidade": "-7", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Machado duplo", "dano": "2d6", "penalidade": "-8", "alcance": null, "preco": "600", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Machado Grande", "dano": "1d6+3", "penalidade": "-7", "alcance": null, "preco": "200", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Main Guache", "dano": "1d6-1", "penalidade": "-4", "alcance": null, "preco": "30", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Malho", "dano": "1d6", "penalidade": "-7", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Mangual Atroz", "dano": "2d6", "penalidade": "-15", "alcance": null, "preco": "900", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Mangual Leve", "dano": "1d6+1", "penalidade": "-6", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Mangual Pesado/ Infantaria", "dano": "1d10", "penalidade": "-9", "alcance": null, "preco": "150", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Manopla com garras", "dano": "1d3+1", "penalidade": "-1", "alcance": null, "preco": "300", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Martelo com Gancho", "dano": "1d6+2", "penalidade": "-4", "alcance": null, "preco": "200", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Martelo de Combate", "dano": null, "penalidade": null, "alcance": null, "preco": "120", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Martelo Leve", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Martelo Pesado", "dano": "1d6+2", "penalidade": "-5", "alcance": null, "preco": "45", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Martelo Lucerno", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "70", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Meia-Lança", "dano": "1d6-1", "penalidade": "-5", "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Morningstar", "dano": "1d6+2", "penalidade": "-5", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Nagamaki", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Naginata", "dano": "1d6+2", "penalidade": "-4", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Ninja-to", "dano": "1d10-1", "penalidade": "-7", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Curta"}, {"item": "Nunchaku", "dano": "1d6", "penalidade": "-3", "alcance": null, "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Bastão / Cajado"}, {"item": "Partisan", "dano": "1d10", "penalidade": "-6", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Pedras para Funda (10)", "dano": null, "penalidade": null, "alcance": null, "preco": "1", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Funda"}, {"item": "Picareta Leve", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "40", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Picareta Pesada", "dano": "1d10", "penalidade": "-8", "alcance": null, "preco": "80", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Maça / Martelo"}, {"item": "Pique", "dano": "1d6-1", "penalidade": "-5", "alcance": "15-30", "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Ranseur", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "100", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Rapier", "dano": "1d6+1", "penalidade": "-4", "alcance": null, "preco": "70", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Rede", "dano": null, "penalidade": null, "alcance": null, "preco": "200", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Sabre", "dano": "1d6+1", "penalidade": "-6", "alcance": null, "preco": "200", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Sai", "dano": "1d6+2", "penalidade": "-2", "alcance": null, "preco": "10", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Shuriken", "dano": "1d3", "penalidade": "-1", "alcance": "50-100", "preco": "10", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Azagaia"}, {"item": "Sianghan, médio", "dano": "1d6", "penalidade": "-1", "alcance": null, "preco": "30", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Sianghan, pequeno", "dano": "1d6-2", "penalidade": "-1", "alcance": null, "preco": "20", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Adaga / Faca"}, {"item": "Spetum", "dano": "1d10", "penalidade": "-8", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Terçado", "dano": "1d6+2", "penalidade": "-6", "alcance": null, "preco": "400", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Longa"}, {"item": "Tonfa", "dano": "1d3", "penalidade": "-1", "alcance": null, "preco": "5", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Bastão / Cajado"}, {"item": "Tridente", "dano": "1d6", "penalidade": "-6", "alcance": null, "preco": "150", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Lança"}, {"item": "Urgrosh Anão", "dano": "1d6+2–1d6", "penalidade": "-8", "alcance": null, "preco": "500", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Machado de Combate"}, {"item": "Virote de Besta (10)", "dano": null, "penalidade": null, "alcance": null, "preco": "10", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Leve"}, {"item": "Virotes para besta de repetição (5)", "dano": null, "penalidade": null, "alcance": null, "preco": "10", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Besta Pesada"}, {"item": "Voulgue", "dano": "1d6+3", "penalidade": "-7", "alcance": null, "preco": "50", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Alabarda / Foice"}, {"item": "Wakizashi", "dano": "2d6", "penalidade": "-3", "alcance": null, "preco": "3000", "categoria": "armas", "tipo": "corpo_a_corpo", "subgrupo_arma": "Espada Curta"}, {"item": "Zarabatana", "dano": "1d3", "penalidade": "-4", "alcance": "50-100", "preco": "50", "categoria": "armas", "tipo": "longo_alcance", "subgrupo_arma": "Zarabatana"}, {"item": "Alforje grande (200 kg)", "preco": "40", "categoria": "arreios_armaduras_montaria"}, {"item": "Alforje, pequeno (100 kg)", "preco": "30", "categoria": "arreios_armaduras_montaria"}, {"preco": "2.000", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria grande - Leve"}, {"preco": "4.800", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria grande - Semi pesada"}, {"preco": "12.000", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria grande - Pesada"}, {"preco": "1.000", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria média - Leve"}, {"preco": "2.400", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria média - Semi pesada"}, {"preco": "6000", "categoria": "arreios_armaduras_montaria", "item": "Armadura de montaria média - Pesada"}, {"item": "Arreio de Carroça", "preco": "20", "categoria": "arreios_armaduras_montaria"}, {"item": "Cabresto", "preco": "5", "categoria": "arreios_armaduras_montaria"}, {"item": "Ferradura e colocação", "preco": "10", "categoria": "arreios_armaduras_montaria"}, {"item": "Freio e Rédeas", "preco": "20", "categoria": "arreios_armaduras_montaria"}, {"item": "Junta (boi)", "preco": "30", "categoria": "arreios_armaduras_montaria"}, {"item": "Manta de seda", "preco": "30", "categoria": "arreios_armaduras_montaria"}, {"item": "Parelha (cavalo)", "preco": "50", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela de carga", "preco": "50", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela de carga, exótica", "preco": "150", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela de Montaria", "preco": "100", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela de montaria, exótica", "preco": "200", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela militar", "preco": "200", "categoria": "arreios_armaduras_montaria"}, {"item": "Sela militar exótica", "preco": "600", "categoria": "arreios_armaduras_montaria"}, {"item": "Acônito (anti-lobisomem)", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Agulha, de costura", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Algemas", "preco": "150", "categoria": "objetos_comuns"}, {"item": "Algemas, obra-prima", "preco": "5.000", "categoria": "objetos_comuns"}, {"item": "Aljava (capacidade de 50 flechas)", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Ampulheta", "preco": "200", "categoria": "objetos_comuns"}, {"item": "Anel, de assinatura", "preco": "50", "categoria": "objetos_comuns"}, {"item": "Anzol", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Apito", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Aríete portátil", "preco": "100", "categoria": "objetos_comuns"}, {"item": "Arpéu", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Balança de mercador", "preco": "20", "categoria": "objetos_comuns"}, {"item": "Balde (1 kg)", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Barril, pequeno (15 kg)", "preco": "20", "categoria": "objetos_comuns"}, {"item": "Baú, grande (200 kg)", "preco": "16", "categoria": "objetos_comuns"}, {"item": "Baú, pequeno (12,5 kg)", "preco": "7", "categoria": "objetos_comuns"}, {"item": "Bolsa de componentes mágicos", "preco": "50", "categoria": "objetos_comuns"}, {"item": "Bronze, 1kg", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Cadeado Bom", "preco": "1.000", "categoria": "objetos_comuns"}, {"item": "Cadeado razoável", "preco": "200", "categoria": "objetos_comuns"}, {"item": "Caneco de cerâmica", "preco": "2", "categoria": "objetos_comuns"}, {"item": "Caneta tinteiro", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Cantil (2 kg)", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Cera para lacrar, 500g", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Cera para vela, 500g", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Cesta, grande (0,5 kg)", "preco": "2", "categoria": "objetos_comuns"}, {"item": "Clepsidra", "preco": "10.000", "categoria": "objetos_comuns"}, {"item": "Coberta de Inverno", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Corda, 15m", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Corda, fio de seda, 15m", "preco": "100", "categoria": "objetos_comuns"}, {"item": "Corrente, leve, o metro", "preco": "30", "categoria": "objetos_comuns"}, {"item": "Equipamento de Ladrão, obra prima", "preco": "1.000", "categoria": "objetos_comuns"}, {"item": "Escada, 3m", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Esmeril", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Frasco de água benta", "preco": "250", "categoria": "objetos_comuns"}, {"item": "Frasco de Óleo", "preco": "2", "categoria": "objetos_comuns"}, {"item": "Gancho de escalada", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Grimório de mago (em branco)", "preco": "150", "categoria": "objetos_comuns"}, {"item": "Instrumento musical", "preco": "50 a 1.000", "categoria": "objetos_comuns"}, {"item": "Kit de escalada", "preco": "800", "categoria": "objetos_comuns"}, {"item": "Kit de Primeiros Socorros", "preco": "500", "categoria": "objetos_comuns"}, {"item": "Laboratório de Alquimia", "preco": "500", "categoria": "objetos_comuns"}, {"item": "Lanterna comum", "preco": "70", "categoria": "objetos_comuns"}, {"item": "Lanterna furta-fogo", "preco": "120", "categoria": "objetos_comuns"}, {"item": "Lenha, por dia", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Lente de aumento", "preco": "1.000", "categoria": "objetos_comuns"}, {"item": "Lona, por m²", "preco": "4", "categoria": "objetos_comuns"}, {"item": "Luneta", "preco": "10.000", "categoria": "objetos_comuns"}, {"item": "Marreta", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Martelo", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Martelo de píton", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Mochila", "preco": "20", "categoria": "objetos_comuns"}, {"item": "Ouro, 1kg", "preco": "1.000", "categoria": "objetos_comuns"}, {"item": "Pá", "preco": "20", "categoria": "objetos_comuns"}, {"item": "Panela de Ferro", "preco": "5", "categoria": "objetos_comuns"}, {"item": "Papel, folha", "preco": "4", "categoria": "objetos_comuns"}, {"item": "Papiro, folha", "preco": "3", "categoria": "objetos_comuns"}, {"item": "Parafina", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Odre de vidro", "preco": "8", "categoria": "objetos_comuns"}, {"item": "Pé de cabra", "preco": "20", "categoria": "objetos_comuns"}, {"item": "Pequeno Telescópio", "preco": "100.000", "categoria": "objetos_comuns"}, {"item": "Perdeneira e Isqueiro", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Perfume, frasco", "preco": "30", "categoria": "objetos_comuns"}, {"item": "Pergaminho, folha", "preco": "2", "categoria": "objetos_comuns"}, {"item": "Píton", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Porta mapas", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Porta moedas/joias", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Prata, 1kg", "preco": "100", "categoria": "objetos_comuns"}, {"item": "Relógio de água", "preco": "8.000", "categoria": "Sabão, 500g"}, {"item": "Sacos e Bolsas, grandes", "preco": "50", "categoria": "objetos_comuns"}, {"item": "Saos e Bolsas, pequenos", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Símbolo Sagrado de prata", "preco": "250", "categoria": "objetos_comuns"}, {"item": "Símbolo Sagrado de Madeira", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Sino", "preco": "10", "categoria": "objetos_comuns"}, {"item": "Tenda, grande", "preco": "75", "categoria": "objetos_comuns"}, {"item": "Tenda, pavilhão", "preco": "100", "categoria": "objetos_comuns"}, {"item": "Tenda, pequena", "preco": "50", "categoria": "objetos_comuns"}, {"item": "Tinta, frasco", "preco": "75", "categoria": "objetos_comuns"}, {"item": "Tochas, meia dúzia", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Vara, 3m", "preco": "2", "categoria": "objetos_comuns"}, {"item": "Vela", "preco": "1", "categoria": "objetos_comuns"}, {"item": "Armadura Acolchoada", "preco": 50, "categoria": "armadura", "equipamento": {"slot": "base", "ip": 2, "penalidade_dex": -1, "penalidade_agi": 0}}, {"item": "Armadura Brigantina", "preco": 1200, "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 5, "penalidade_dex": -2, "penalidade_agi": -4}}, {"item": "Armadura de Anéis", "preco": 800, "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 2, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Armadura de Batalha", "preco": "15.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 5, "penalidade_dex": -3, "penalidade_agi": -6}}, {"item": "Armadura de Bronze", "preco": "4.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 5, "penalidade_dex": -2, "penalidade_agi": -5}}, {"item": "Armadura de Couro", "preco": "100", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 1, "penalidade_dex": -1, "penalidade_agi": 0}}, {"item": "Armadura de Couro Batido", "preco": "250", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 1, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Armadura de Escamas", "preco": "1.200", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 2, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Armadura Laudel", "preco": "30", "categoria": "armadura", "equipamento": {"slot": "base", "ip": 2, "penalidade_dex": -3, "penalidade_agi": -2}}, {"item": "Brunea", "preco": "500", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 2, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Camisão de Cota de Malha", "preco": "1.000", "categoria": "armadura", "equipamento": {"slot": "base", "ip": 3, "penalidade_dex": -3, "penalidade_agi": -3}}, {"item": "Capacete de Couro", "preco": "20", "categoria": "armadura", "equipamento": {"slot": "cabeca", "ip": 1, "penalidade_dex": 0, "penalidade_agi": 0}}, {"item": "Corselete de Ferro", "preco": "2.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 4, "penalidade_dex": -2, "penalidade_agi": -4}}, {"item": "Corselete de Malha", "preco": "350", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 3, "penalidade_dex": -2, "penalidade_agi": -1}}, {"item": "Corselete de Placas", "preco": "2.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 5, "penalidade_dex": -2, "penalidade_agi": -4}}, {"item": "Corselete de Tecido", "preco": "80", "categoria": "armadura", "equipamento": {"slot": "base", "ip": 1, "penalidade_dex": -1, "penalidade_agi": 0}}, {"item": "Cota de Malha", "preco": "1.500", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 4, "penalidade_dex": -4, "penalidade_agi": -3}}, {"item": "Cota de Talas", "preco": "2.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 5, "penalidade_dex": -4, "penalidade_agi": -4}}, {"item": "Elmo Camal", "preco": "55", "categoria": "armadura", "equipamento": {"slot": "cabeca", "ip": 1, "penalidade_dex": 0, "penalidade_agi": 0}}, {"item": "Elmo Celada", "preco": "100", "categoria": "armadura", "equipamento": {"slot": "cabeca", "ip": 1, "penalidade_dex": 0, "penalidade_agi": 0}}, {"item": "Escudo Broquel", "preco": "150", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 1, "penalidade_dex": 0, "penalidade_agi": 0}}, {"item": "Escudo de Aço, grande", "preco": "200", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 7, "penalidade_dex": -4, "penalidade_agi": -2}}, {"item": "Escudo de Aço, pequeno", "preco": "90", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 5, "penalidade_dex": -3, "penalidade_agi": -1}}, {"item": "Escudo de Corpo", "preco": "300", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 10, "penalidade_dex": -5, "penalidade_agi": -3, "obs": "veja descrição"}}, {"item": "Escudo de Madeira, Grande", "preco": "70", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 6, "penalidade_dex": -3, "penalidade_agi": -2}}, {"item": "Escudo de Madeira, Pequeno", "preco": "30", "categoria": "armadura", "equipamento": {"slot": "escudo", "ip": 3, "penalidade_dex": -1, "penalidade_agi": 0}}, {"item": "Gibão de Peles", "preco": "150", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 1, "penalidade_dex": -1, "penalidade_agi": 0}}, {"item": "Loriga Segmentada", "preco": "250", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 2, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Meia Armadura", "preco": "6.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 4, "penalidade_dex": -2, "penalidade_agi": -4}}, {"item": "Peitoral de Aço", "preco": "2.000", "categoria": "armadura", "equipamento": {"slot": "torso", "ip": 3, "penalidade_dex": -1, "penalidade_agi": -2}}, {"item": "Arma Obra-Prima", "dano": "10", "penalidade": null, "alcance": null, "preco": "+3000", "categoria": "modificadores_armas"}, {"item": "Armadura Obra-prima", "categoria": "modificadores_armadura", "preco": "1.500", "equipamento": {"modificador_dex": 1, "modificador_agi": 1}, "descricao": "Sua penalidade por armadura é diminuída em 1 (para DEX e AGI)."}, {"item": "Escudo Obra-prima", "categoria": "modificadores_escudo", "preco": "1.500", "equipamento": {"modificador_dex": 1, "modificador_agi": 1}, "descricao": "Sua penalidade por armadura é diminuída em 1 (para DEX e AGI)."}, {"item": "Cravo para Escudos", "categoria": "modificadores_escudo", "preco": "100", "equipamento": {"efeito_dano": "1d6"}, "descricao": "Transformam o escudo em uma arma que causa 1d6 de dano, independente do tamanho. Requer pontos em Ataque na Perícia Escudos."}, {"item": "Cravos para armadura", "categoria": "modificadores_armadura", "preco": "500", "equipamento": {"efeito_dano_adicional": "1d6"}, "descricao": "Sempre que o personagem agarrar o oponente ou sair em ataque total contra ele, pode causar 1d6 de dano adicional."}]$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'familiares',
    'Familiares e Bônus Arcanos',
    'Modelos de familiares para magos e seus respectivos bônus.',
    $JSON${"familiares": {"gato": {"animal": "Gato", "atributos": {"CON": 3, "FR": 2, "DEX": 2, "AGI": 16, "INT": 2, "WILL": 1, "PER": 18, "CAR": 3, "PV": 2, "IP": 0}, "pericias": [{"pericia": "Mordida", "chance_acerto": 15, "dano": "1d3"}], "habilidades": [{"habilidade": "Furtividade Ampliada", "efeito": "Arcano recebe +10% em testes de Furtividade a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "pericia", "campo_comparacao": "grupo", "chave": "Furtividade", "valor": 10, "condicao": "Arcano recebe +10% em testes de Furtividade a menos de 1 metro de distância"}}, "falcao": {"animal": "Falcão", "atributos": {"CON": 4, "FR": 1, "DEX": 1, "AGI": 15, "INT": 3, "WILL": 3, "PER": 18, "CAR": 4, "PV": 3, "IP": 0}, "pericias": [{"pericia": "Mordida", "chance_acerto": 50, "dano": "1d6 a 1d10"}], "habilidades": [{"habilidade": "Visão Aguçada", "efeito": "Arcano recebe +10% em todos os testes ligados à visão a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "atributo", "campo_comparacao": "atributo", "chave": "PER", "valor": 10, "condicao": "Arcano recebe +10% em todos os testes ligados à visão (Percepção - PER) a menos de 1 metro de distância"}}, "coruja": {"animal": "Coruja", "atributos": {"CON": 3, "FR": 1, "DEX": 1, "AGI": 10, "INT": 3, "WILL": 3, "PER": 18, "CAR": 4, "PV": 3, "IP": 0}, "pericias": [{"pericia": "Mordida", "chance_acerto": 25, "dano": "1d3 a 1d10"}], "habilidades": [{"habilidade": "Visão na Penumbra", "efeito": "Arcano consegue enxergar na penumbra a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "utilidade", "campo_comparacao": "utilidade", "chave": "Visão na Penumbra", "valor": 0, "condicao": "Arcano consegue enxergar na penumbra a menos de 1 metro de distância"}}, "rato": {"animal": "Rato", "atributos": {"CON": 1, "FR": 1, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 0, "PER": 15, "CAR": 0, "PV": 1, "IP": 0}, "pericias": [{"pericia": "Mordida", "chance_acerto": 10, "dano": "1d2"}], "habilidades": [{"habilidade": "Resistência Física", "efeito": "Arcano recebe +10% em testes de Resistência por Constituição (CON) a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "atributo", "campo_comparacao": "atributo", "chave": "CON", "valor": 10, "condicao": "Arcano recebe +10% em testes de Resistência por Constituição (CON) a menos de 1 metro de distância"}}, "texugo": {"animal": "Texugo", "atributos": {"CON": 8, "FR": 4, "DEX": 2, "AGI": 16, "INT": 2, "WILL": 1, "PER": 12, "CAR": 5, "PV": 6, "IP": 0}, "pericias": [{"pericia": "Garra", "chance_acerto": 25, "dano": "1d2"}], "habilidades": [{"habilidade": "Reflexos Rápidos", "efeito": "Arcano recebe +10% em testes de Resistência por Agilidade (AGI) a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "atributo", "campo_comparacao": "atributo", "chave": "AGI", "valor": 10, "condicao": "Arcano recebe +10% em testes de Resistência por Agilidade (AGI) a menos de 1 metro de distância"}}, "lagarto": {"animal": "Lagarto", "atributos": {"CON": 5, "FR": 1, "DEX": 2, "AGI": 12, "INT": 2, "WILL": 1, "PER": 8, "CAR": 2, "PV": 3, "IP": 1}, "pericias": [{"pericia": "Mordida", "chance_acerto": 20, "dano": "1d3+1"}], "habilidades": [{"habilidade": "Escalada Fluida", "efeito": "Arcano recebe +10% em testes de Escalada a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "pericia", "campo_comparacao": "subgrupo", "chave": "Escalada", "parent_grupo": "Esportes", "valor": 10, "condicao": "Arcano recebe +10% em testes de Escalada a menos de 1 metro de distância"}}, "morcego": {"animal": "Morcego", "atributos": {"CON": 5, "FR": 1, "DEX": 1, "AGI": 15, "INT": 3, "WILL": 3, "PER": 18, "CAR": 2, "PV": 1, "IP": 0}, "pericias": [{"pericia": "Mordida", "chance_acerto": 10, "dano": "1d3"}], "habilidades": [{"habilidade": "Audição Aguçada", "efeito": "Arcano recebe +10% em testes de Escutar a menos de 1 metro de distância."}, {"habilidade": "Prontidão", "efeito": "Em contato físico, tanto o Arcano quanto o Familiar realizam todos os testes de Percepção (PER) como Fáceis."}, {"habilidade": "Vínculo", "efeito": "Comunicação telepática e transmissão de sensações a até 1,5 km de distância (incapazes de falar mutualmente ou ver o que o outro vê)."}, {"habilidade": "Evasão", "efeito": "Sempre que precisar fazer um teste de Agilidade (AGI) para reduzir o dano à metade, reduz o dano a zero se passar."}, {"habilidade": "Partilhar Magias", "efeito": "Todas as magias sustentáveis lançadas sobre o Arcano afetam também o Familiar a até 1 metro de distância, sem consumir PMs extras."}], "bonus_arcano": {"tipo": "pericia", "campo_comparacao": "grupo", "chave": "Escutar", "valor": 10, "condicao": "Arcano recebe +10% em testes de Escutar a menos de 1 metro de distância"}}}}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'montaria',
    'Montarias e Animais',
    'Modelos de animais de montaria com estatísticas e atributos.',
    $JSON${"montarias_base": [{"id": "cavalo_carga_montaria", "nome": "Cavalo de Carga ou Montaria", "categoria": "Comum", "atributos": {"CON": 30, "FR": 32, "DEX": 5, "AGI": 15, "INT": 5, "WILL": 5, "PER": 20, "CAR": 5}, "pv_base": 32, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 25, "dano_formula": "1d6"}, {"nome": "Coice", "pericia_porcentagem": 40, "dano_formula": "2d6"}], "especiais": ["Partilhar Magias", "Resistência"]}, {"id": "cavalo_guerra_leve", "nome": "Cavalo de Guerra Leve", "categoria": "Guerra", "atributos": {"CON": 30, "FR": 32, "DEX": 5, "AGI": 15, "INT": 5, "WILL": 5, "PER": 20, "CAR": 5}, "pv_base": 32, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 25, "dano_formula": "1d6+2"}, {"nome": "Coice", "pericia_porcentagem": 40, "dano_formula": "2d6+3"}], "especiais": ["Partilhar Magias", "Resistência"]}, {"id": "cavalo_guerra_medio", "nome": "Cavalo de Guerra Médio", "categoria": "Guerra", "atributos": {"CON": 30, "FR": 32, "DEX": 5, "AGI": 15, "INT": 5, "WILL": 5, "PER": 20, "CAR": 5}, "pv_base": 32, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 35, "dano_formula": "1d6+4"}, {"nome": "Coice", "pericia_porcentagem": 50, "dano_formula": "2d6+5"}], "especiais": ["Partilhar Magias", "Resistência"]}, {"id": "cavalo_guerra_pesado", "nome": "Cavalo de Guerra Pesado", "categoria": "Guerra", "atributos": {"CON": 30, "FR": 32, "DEX": 5, "AGI": 15, "INT": 5, "WILL": 5, "PER": 20, "CAR": 5}, "pv_base": 32, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 45, "dano_formula": "2d6"}, {"nome": "Coice", "pericia_porcentagem": 60, "dano_formula": "3d6"}], "especiais": ["Partilhar Magias", "Resistência"]}, {"id": "ponei_comum", "nome": "Pônei Comum", "categoria": "Comum", "atributos": {"CON": 25, "FR": 28, "DEX": 5, "AGI": 12, "INT": 4, "WILL": 5, "PER": 15, "CAR": 7}, "pv_base": 27, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 20, "dano_formula": "1d3"}, {"nome": "Coice", "pericia_porcentagem": 40, "dano_formula": "1d6+2"}], "especiais": ["Partilhar Magias", "Resistência"]}, {"id": "ponei_guerra", "nome": "Pônei de Guerra", "categoria": "Guerra", "atributos": {"CON": 30, "FR": 30, "DEX": 5, "AGI": 16, "INT": 4, "WILL": 5, "PER": 20, "CAR": 5}, "pv_base": 32, "ip_base": 1, "ataques": [{"nome": "Mordida", "pericia_porcentagem": 25, "dano_formula": "1d6"}, {"nome": "Coice", "pericia_porcentagem": 40, "dano_formula": "2d6"}], "especiais": ["Partilhar Magias", "Resistência"]}]}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'levelup',
    'Regras de Avanço de Nível',
    'Tabela de pontos de atributo, perícia e regras de level up.',
    $JSON${"niveis_personagem": {"1": {"exp_necessaria": 0, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 0, "pontos_magia": 0, "focus": 0}, "2": {"exp_necessaria": 5, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 1, "pericias": 35, "pontos_magia": 1, "focus": 1}, "3": {"exp_necessaria": 15, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "4": {"exp_necessaria": 30, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "5": {"exp_necessaria": 50, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 1, "pericias": 35, "pontos_magia": 1, "focus": 1}, "6": {"exp_necessaria": 80, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "7": {"exp_necessaria": 120, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "8": {"exp_necessaria": 180, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 1, "pericias": 35, "pontos_magia": 1, "focus": 1}, "9": {"exp_necessaria": 250, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "10": {"exp_necessaria": 400, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "11": {"exp_necessaria": 550, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 1, "pericias": 35, "pontos_magia": 1, "focus": 1}, "12": {"exp_necessaria": 800, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "13": {"exp_necessaria": 1100, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}, "14": {"exp_necessaria": 1600, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 1, "pericias": 35, "pontos_magia": 1, "focus": 1}, "15": {"exp_necessaria": 2200, "pv_bonus": 1, "atributos": 1, "aprimoramentos": 0, "pericias": 35, "pontos_magia": 1, "focus": 1}}, "niveis_montaria": {"aprimoramento": "Montaria Especial", "tipo_progressao": "faixa_nivel_estatico", "regra_calculo": "Os valores de PV, IP, FR e INT sobrescrevem os modificadores anteriores com base no nivel atual do personagem. Os especiais sao cumulativos.", "niveis": {"1-3": {"pv_bonus": 2, "ip_bonus": 0, "fr_bonus": 1, "int_bonus": 0, "especiais": ["Partilhar Magias", "Partilhar Resistencia"]}, "4-6": {"pv_bonus": 5, "ip_bonus": 1, "fr_bonus": 2, "int_bonus": 1, "especiais": ["Partilhar Magias", "Partilhar Resistencia"]}, "7-10": {"pv_bonus": 7, "ip_bonus": 1, "fr_bonus": 3, "int_bonus": 2, "especiais": ["Partilhar Magias", "Partilhar Resistencia"]}, "11+": {"pv_bonus": 10, "ip_bonus": 2, "fr_bonus": 4, "int_bonus": 3, "especiais": ["Partilhar Magias", "Partilhar Resistencia", "Protecao a Magia 1d6"]}}}, "niveis_familiar": {"aprimoramento": "Familiares", "tipo_progressao": "faixa_nivel_estatico", "regra_calculo": "Os bonus de IP e INT sobrescrevem os modificadores anteriores. Os especiais basicos (Prontidao, Vinculo, Evasao) estao ativos desde o nivel 1 e acumulam com os novos.", "niveis": {"1-2": {"ip_natural_bonus": 0, "int_bonus": 1, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias"]}, "3-4": {"ip_natural_bonus": 0, "int_bonus": 1, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque"]}, "5-6": {"ip_natural_bonus": 1, "int_bonus": 2, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano"]}, "7-8": {"ip_natural_bonus": 1, "int_bonus": 2, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano"]}, "9-10": {"ip_natural_bonus": 2, "int_bonus": 2, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano"]}, "11-12": {"ip_natural_bonus": 2, "int_bonus": 3, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano", "Protecao a Magia 1d6"]}, "13-14": {"ip_natural_bonus": 3, "int_bonus": 3, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano", "Protecao a Magia 1d6", "Espionar Familiar"]}, "15+": {"ip_natural_bonus": 3, "int_bonus": 4, "especiais": ["Prontidao", "Vinculo", "Evasao", "Partilhar Magias", "Toque", "Falar com o Arcano", "Protecao a Magia 1d6", "Espionar Familiar"]}}}, "niveis_companheiro": {"aprimoramento": "Companheiro Animal", "tipo_progressao": "incremental_por_nivel", "regra_calculo": "Pontos Totais = Base + ((Nivel_Atual - Nivel_Entrada) * Ganho_Por_Nivel). O nivel_entrada padrao eh o nivel em que o companheiro foi adquirido (geralmente 1 ou 2).", "valores_base": {"pontos_atributo": 80, "pontos_pericia": 50, "int_maxima": 2}, "ganho_por_nivel_adicional": {"pontos_atributo": 5, "pontos_pericia": 20}, "especiais": ["Ganha todos os ataques e habilidades raciais da criatura base sem custos de pontos"]}}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'regras_jogo',
    'Guia Rápido de Regras e Sanidade',
    'Mecânicas de testes 1d100, combate, estágios de sanidade e fluxo de jogo.',
    $JSON$[{"introdução_title": "🎲 Como Jogar Daemon RPG: Guia Rápido", "introdução_subtitle": "Bem-vindo ao **FICHANATOR2000**! Se você já terminou de criar a sua ficha e quer saber como o jogo funciona na prática, este guia foi feito para você. O Sistema Daemon é simples, direto e focado na interpretação. \n\nAqui está tudo o que você precisa saber para dar seus primeiros passos!"}, {"title1": "👥 1. O Básico do RPG", "content1": "O RPG é um jogo de narrativa compartilhada.\n* **O Mestre (DM):** É quem cria a história, descreve os cenários, controla os monstros e atua como o juiz das regras.\n* **Os Jogadores:** Cada um controla um personagem (a ficha que você acabou de criar) e decide suas ações na história.\n\n**Como funciona o fluxo?** O Mestre descreve uma situação ➡️ Você diz o que seu personagem quer fazer ➡️ Os dados (ou suas habilidades) determinam se você conseguiu."}, {"title2": "🌍 2. O Universo (Daemon Medieval)", "content2": "As campanhas medievais da Daemon costumam se passar em mundos de fantasia clássica ou cenários históricos com toques sobrenaturais (como a Europa feudal misteriosa).\n* Espere encontrar cavaleiros, elfos, magos, deuses antigos e criaturas sombrias.\n* A magia existe, mas muitas vezes ela é misteriosa, poderosa e exige rituais ou intenso foco mental."}, {"title3": "🎲 3. A Regra de Ouro: Como fazer Testes?", "content3": "No Sistema Daemon, quase tudo é resolvido com um **teste de porcentagem (%)**, usando um dado de 100 lados (ou **1d100**, que na mesa real são representados por dois dados de 10 lados).\n\nSua ficha define a sua porcentagem de sucesso em cada perícia (ex: *Espada Longa 40%*, *Furtividade 35%*).\n\n1. **O Mestre pede o teste:** \"Role um teste de Procurar\".\n2. **Você joga o 1d100:**\n   * **SUCESSO:** Se o número que cair no dado for **IGUAL ou MENOR** que o valor na sua ficha.\n   * **FALHA:** Se o número for **MAIOR** que o valor na sua ficha.\n\n> 💡 **Exemplo:** Se você tem *Rastrear 50%* e o dado rola `42`, você teve sucesso! Se rolar `55`, você falhou.\n\n*Nota: O Mestre pode dar bônus ou penalidades na sua porcentagem dependendo da dificuldade da situação.*"}, {"title4": "⚔️ 4. O Combate (Passo a Passo)", "content4": "Quando o sangue corre e a iniciativa é puxada, o combate funciona em turnos:\n\n1. **Iniciativa:** Define a ordem de quem age primeiro (baseada nos seus reflexos/atributos).\n2. **Sua Vez (Ação):** No seu turno, você geralmente pode fazer **uma ação de ataque** (ou usar magia) e **um movimento**.\n3. **Atacando:** Você rola 1d100 contra a sua perícia com a arma usada (ex: *Machado 45%*). Se rolar igual ou menor, você acertou!\n4. **Defesa (A Grande Diferença):** Quem está sendo atacado tem direito a tentar se defender jogando 1d100 na perícia *Esquiva* ou *Bloqueio*. Se o defensor passar no teste dele, ele evita o seu dano!\n5. **Dano e Proteção:** Se o ataque acertar e o alvo falhar na defesa, você rola os dados de dano da arma. A Armadura do alvo absorve uma parte fixa desse dano (IP - Índice de Proteção). O que sobrar é subtraído dos **PVs (Pontos de Vida)** dele."}, {"title5": "🔮 5. Magia e Fé", "content5": "Se você joga com um feiticeiro, bruxo ou clérigo, a mágica na Daemon é maleável e dividida em:\n* **Formas e Caminhos (Focus):** Você combina elementos (Caminhos como *Fogo, Terra, Luz, Trevas*) com ações (Formas como *Criar, Controlar, Transformar*).\n* **Pontos de Magia (PMs):** Usar feitiços gasta seus PMs. Se eles zerarem, você fica exausto e não consegue conjurar mais nada até descansar.\n* **Livre e Criativa:** Muitas vezes você pode sugerir efeitos ao mestre combinando seus pontos de Focus em vez de apenas ler uma lista de magias prontas!"}, {"title6": "🧠 6. Mantendo a Sanidade", "content6": "Fique atento! Dependendo dos monstros que enfrentar ou dos traumas que sofrer, o Mestre pode pedir um **Teste de Vontade** baseado na sua **Força de Vontade (WILL)**. Falhar consecutivamente pode abalar a mente do seu herói, fazendo-o passar por estados de instabilidade mental que dão penalidades temporárias em seus atributos.\n\n### **Estágios de Sanidade**\n\n#### **Estágio 1: Saudável**\n* **Sanidade**: Mais que 100\n* **Descrição**: Mente Estável. O personagem demonstra pleno autocontrole, clareza de pensamentos e resiliência psicológica diante dos horrores e traumas do mundo. Está totalmente dentro de si e operando em seu ápice mental.\n* **Efeitos e Penalidades**: \n  * Nenhum modificador negativo. \n  * Testes de perícia e atributos operam normalmente.\n\n#### **Estágio 2: Afetado**\n* **Sanidade**: Entre 75 e 99.\n* **Descrição**: Mente Abalada. Sinais de melancolia profunda, tristeza persistente, ansiedade latente e sobressaltos começam a emergir. O foco do personagem vacila quando sob pressão ou diante de gatilhos emocionais.\n* **Efeitos e Penalidades**: \n  * Desvantagem em testes de Perícia e Atributos realizados em situações de estresse, perigo ou combate.\n\n#### **Estágio 3: Instável**\n* **Sanidade**: Entre 50 e 74\n* **Descrição**: Mente Instável. Um desconforto existencial avassalador consome o indivíduo. Pensamentos intrusivos constantes, princípios depressivos e uma visão altamente tendenciosa ou pessimista da realidade começam a nublar o raciocínio prático.\n* **Efeitos e Penalidades**: \n  * Penalidade constante de **-1 em Inteligência (INT)**.\n  * Desvantagem permanente em todos os testes de Perícia e Atributos (independentemente de estarem ou não em combate).\n\n#### **Estágio 4: Degenerado**\n* **Sanidade**: Entre 25 e 49\n* **Descrição**: Mente degenerada. Completa indiferença a si mesmo. Uma depressão profundo, ataques de pânico, paranoia e deturpação tomam sua mente. O horror toma forma em seu consciente: tudo e todos a sua volta perdem o valor e o significado\n* **Efeitos e Penalidades**: \n  * Penalidade constante de **-1 em Inteligência (INT)**.\n  * Penalidade constante de **-1 em Força de Vontade (WILL)**.\n  * Desvantagem permanente em todos os testes de Perícia e Atributos (independentemente de estarem ou não em combate).\n\n#### **Estágio 5: Louco**\n* **Sanidade**: Entre 1 e 24.\n* **Descrição**: Mente Deturpada. O limiar da loucura foi cruzado. A tristeza e a ansiedade deram lugar ao horror absoluto que agora toma a mente. O personagem ouve vozes, manifesta alucinações visuais esporádicas e é atormentado por um mix descontrolado de emoções irracionais.\n* **Efeitos e Penalidades**: \n  * Penalidade constante de **-2 em Inteligência (INT)**.\n  * Penalidade constante de **-3 em Força de Vontade (WILL)**.\n  * Penalidade constante de **-1 em Carisma (CAR)**.\n  * Desvantagem permanente em todos os testes.\n  * **Perda de Controle**: O Mestre pode assumir o controle de determinadas ações do personagem ou exigir testes para que ele execute impulsos absurdos ou irracionais.\n\n#### **Estágio 6: Suicida**\n* **Sanidade**: 0.\n* **Descrição**: Juízo Final. A mente quebrou de forma definitiva e sem retorno. O personagem perde totalmente o instinto de autopreservação, sucumbindo ao horror absoluto. Isso resulta em um ato fatal de automutilação, suicídio direto ou catatonia permanente e vegetativa.\n* **Efeitos e Penalidades**: \n  * **Morte**. O personagem se torna psicótico e eventualmente tentará se matar e não há mais salvação pra ele."}]$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO system_rules (system_slug, rule_key, title, description, data, version)
VALUES (
    'daemon',
    'regras_novo_personagem',
    'Guia de Criação de Personagem',
    'Passo a passo oficial das regras de criação de ficha Daemon.',
    $JSON${"markdown": "Bem-vindo à criação de personagens! Siga o passo a passo abaixo para estruturar sua ficha de acordo com as regras oficiais do sistema **Daemon Medieval**.\n\n---\n\n## 1. Atributos Iniciais\nVocê possui **101 pontos** para distribuir livremente entre os 8 atributos básicos do sistema. \n* **Pontuação Mínima:** 10 pontos por atributo (abaixo disso, você possui uma deficiência correlacionada a esse ATRIBUTO).\n* **Pontuação Máxima:** 18 pontos por atributo (para humanos normais).\n\n**Os Atributos são:**\n* **Constituição (CON):** Resistência física e saúde.\n* **Força (FR):** Poder muscular e dano físico.\n* **Destreza (DEX):** Agilidade, reflexos e precisão.\n* **Agilidade (AGI):** Velocidade de deslocamento e iniciativa.\n* **Inteligência (INT):** Raciocínio, memória e aprendizado.\n* **Força de Vontade (WILL):** Determinação e resistência mental.\n* **Percepção (PER):** Prontidão dos sentidos.\n* **Carisma (CAR):** Magnetismo pessoal e persuasão.\n\n---\n\n## 2. Pontos de Aprimoramento\nOs aprimoramentos representam qualidades, vantagens ou defeitos únicos do seu personagem.\n\n* **Pontos Iniciais:** Você começa com **5 pontos** de Aprimoramento.\n* **Uso dos Pontos:** Podem ser gastos para comprar **Aprimoramentos Positivos**.\n* **Defeitos (Aprimoramentos Negativos):** Você pode adquirir **Aprimoramentos Negativos** (desvantagens) para recuperar pontos. \n  * *Regra Limite:* Você pode receber no máximo **3 pontos extras** vindos de Aprimoramentos Negativos (totalizando o teto máximo de 8 pontos para gastar).\n\n---\n\n## 3. Perícias e Habilidades\nAs perícias medem o conhecimento prático e técnico do seu personagem em porcentagem (%).\n\n* **Perícias Mundanas:** Você recebe **pontos iniciais** baseados na sua classe/kit para distribuir em perícias comuns (como Espadas, Furtividade, Cavalgar, etc.).\n* **Perícias Místicas:** Caso seu personagem seja um conjurador de magia ou possua aptidão mística, pontos específicos de perícias místicas serão disponibilizados.\n* **Custo de Evolução:** No nível 1, os pontos são distribuídos diretamente de forma a customizar o conhecimento do seu personagem para enfrentar os primeiros desafios.\n\n---\n\n## 4. Pontos de Vida (PV) e Energia\n* **Pontos de Vida (PV):** Calculados somando a sua **Constituição (CON)** + **Força (FR)** dividido por 2, mais os bônus específicos de nível.\n* **Pontos de Mana (PM) / Focus:** Se aplicável à sua classe mística para a conjuração de magias e rituais.\n\n---\n\n### 💡 Dica de Validação\n*Certifique-se de gastar exatamente os 101 pontos de atributos e validar o saldo de aprimoramentos (Máximo de 5 pontos base + até 3 pontos de desvantagens) antes de avançar para a finalização da sua ficha.*"}$JSON$::jsonb,
    1
)
ON CONFLICT (system_slug, rule_key) DO UPDATE
SET title = EXCLUDED.title,
    description = EXCLUDED.description,
    data = EXCLUDED.data,
    updated_at = CURRENT_TIMESTAMP;

-- 2. Reaplicação do ajuste de rótulo de Familiares (V10)
-- =====================================================================
-- Chronicles RPG - Migration V10: Ajusta o rótulo do aprimoramento Familiares
-- O livro (Cap. 6) restringe Familiares a quem possui Poderes Mágicos,
-- e não a "conjuradores" em geral.
-- =====================================================================

UPDATE system_rules
SET data = jsonb_set(data, '{familiares,nome}', '"Familiares (Requer Poderes Mágicos)"'::jsonb),
    updated_at = CURRENT_TIMESTAMP
WHERE system_slug = 'daemon'
  AND rule_key = 'aprimoramentos'
  AND data -> 'familiares' ->> 'nome' = 'Familiares (Apenas Conjuradores)';

-- 3. Reparo condicional dos 295 monstros oficiais de bestiary_monsters (V3)
DO $REPAIR$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM bestiary_monsters
        WHERE is_official = TRUE
          AND campaign_id IS NULL
          AND row_to_json(bestiary_monsters)::text LIKE '%??%'
    ) THEN
        DELETE FROM bestiary_monsters
        WHERE is_official = TRUE
          AND campaign_id IS NULL;
-- =====================================================================
-- Chronicles RPG - Migration V3: Seed Official Bestiary (Daemon)
-- Total de criaturas oficiais catalogadas: 295
-- =====================================================================

INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Abelha-Gigante',
    'Monstro',
    20,
    3,
    '12 M',
    $ATTR${"CON": 20, "FOR": 15, "DEX": 5, "AGI": 15, "INT": 3, "WILL": 3, "PER": 15, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Agarrar", "descricao_habilidade": "Ao acertar o ataque com as patas dianteiras, não causa dano, mas prende a vítima até que ela seja bem-sucedida em um Teste de Força. Enquanto estiver presa, a vítima não pode atacar e sofre automaticamente uma mordida por turno, causando dano baseado na Força da abelha."}, {"habilidade": "Ferrão Venenoso", "descricao_habilidade": "Pode atacar com o ferrão do abdômen (1d3 + veneno). A vítima deve realizar um Teste de Resistência +1 (CON). Em caso de falha, morre; em caso de sucesso, sofre 3d6 de dano que ignora Armadura. Após usar esse ataque, a abelha perde o ferrão e morre algumas horas depois."}, {"habilidade": "Voo", "descricao_habilidade": "Pode voar com deslocamento de 12 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Água-Viva',
    'Animal',
    15,
    1,
    '3 M',
    $ATTR${"CON": 15, "FOR": 15, "DEX": 7, "AGI": 7, "INT": 3, "WILL": 5, "PER": 5, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Tentáculos Venenosos", "descricao_habilidade": "Realiza até três ataques com os tentáculos (1d2 + veneno). O veneno varia entre 1d6 e 4d6 conforme a espécie. A vítima deve realizar um Teste de Resistência -1. Em caso de falha, sofre 3d6+1 de dano que ignora Armadura, além de receber -1 em todos os Testes pelas próximas horas. Em caso de sucesso, não sofre dano, mas ainda recebe -1 em todos os os Testes por meia hora."}, {"habilidade": "Invisibilidade Aquática", "descricao_habilidade": "Enquanto submersa, possui 95% de invisibilidade devido ao corpo transparente e gelatinoso. Detectá-la exige um Teste Difícil de Percepção."}, {"habilidade": "Ambiente Aquático", "descricao_habilidade": "Pode nadar com deslocamento de 3 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ameba-Gigante',
    'Monstro',
    21,
    4,
    '',
    $ATTR${"CON": 22, "FOR": 17, "DEX": 7, "AGI": 17, "INT": 3, "WILL": 4, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pseudópodes", "descricao_habilidade": "Pode realizar até quatro ataques por turno com pseudópodes. Esses ataques não causam dano, mas a vítima atingida deve passar em um Teste de Força. Em caso de falha, é puxada para o interior da criatura."}, {"habilidade": "Engolfar", "descricao_habilidade": "Criaturas presas em seu interior não conseguem respirar e sofrem 1 ponto de dano por turno causado pelo citoplasma ácido. Esse dano ignora Armadura."}, {"habilidade": "Núcleo Vital", "descricao_habilidade": "O núcleo é o único ponto vulnerável da criatura. Qualquer dano causado ao núcleo destrói imediatamente a ameba. O núcleo possui IP 8 e normalmente só pode ser atingido por ataques à distância; ataques corpo a corpo só podem alcançá-lo por criaturas que estejam dentro da ameba."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Anão',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Infravisão", "descricao_habilidade": "Enxerga naturalmente no escuro por viver em ambientes subterrâneos."}, {"habilidade": "Resistência à Magia", "descricao_habilidade": "Possui resistência natural contra efeitos mágicos."}, {"habilidade": "Resistência Superior", "descricao_habilidade": "Recebe +1 em todos os Testes de Resistência."}, {"habilidade": "Segredo Subterrâneo", "descricao_habilidade": "Tentativas de descobrir magicamente a localização do reino subterrâneo provocam automaticamente um Contra-Ataque Mental contra o conjurador."}, {"habilidade": "Inimigo Tradicional", "descricao_habilidade": "Escolhe um entre orcs, goblinóides ou trolls. Recebe +1 em Habilidade ao lutar contra o grupo escolhido."}, {"habilidade": "Longevidade", "descricao_habilidade": "Vive cerca de 200 anos. Efeitos de envelhecimento têm apenas um terço da eficácia normal."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Aparição',
    'Espírito',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 15, "WILL": 15, "PER": 15, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Possessão", "descricao_habilidade": "Pode possuir uma vítima para concluir seus objetivos. Dependendo da aparição, a possessão pode ser sutil, manipulando a vítima sem que ela perceba, ou total, assumindo completamente seu corpo e mente."}, {"habilidade": "Manifestação Sobrenatural", "descricao_habilidade": "Sua aparência causa medo e geralmente reproduz os sinais de sua morte. Algumas aparições podem provocar nas criaturas próximas as sensações relacionadas à forma como morreram."}, {"habilidade": "Comunicação Espiritual", "descricao_habilidade": "Algumas aparições tentam conversar ou pedir ajuda antes de recorrer à possessão."}, {"habilidade": "Levitação", "descricao_habilidade": "Move-se flutuando, sem necessidade de contato com o solo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Aranha-de-Teia',
    'Monstro',
    12,
    2,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 0, "AGI": 12, "INT": 0, "WILL": 0, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Teia", "descricao_habilidade": "Constrói teias extremamente resistentes e quase invisíveis. Detectá-las exige um Teste de Habilidade -1 (+2 caso a vítima possua Visão Aguçada). Uma criatura presa deve passar em um Teste de Força para se libertar, podendo tentar novamente a cada turno."}, {"habilidade": "Disparo de Teia", "descricao_habilidade": "Pode lançar teia à distância para prender uma vítima, funcionando como Paralisia."}, {"habilidade": "Picada Paralisante", "descricao_habilidade": "Sua mordida injeta um veneno que exige um Teste de Resistência por turno. Em caso de falha, a vítima fica paralisada por até duas semanas ou até receber magia ou poção de cura."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Aranha-Errante',
    'Monstro',
    22,
    3,
    '',
    $ATTR${"CON": 17, "FOR": 17, "DEX": 0, "AGI": 12, "INT": 0, "WILL": 0, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "(1d3 + veneno). Possui cerca de 90% de camuflagem quando imóvel em seu habitat."}, {"habilidade": "Camuflagem Natural", "descricao_habilidade": "Mistura-se perfeitamente a rochas, areia ou vegetação, tornando-se praticamente invisível. Essa camuflagem não é revelada por Infravisão, Ver o Invisível ou Radar. Apenas criaturas com Visão Aguçada podem tentar percebê-la."}, {"habilidade": "Ataque de Emboscada", "descricao_habilidade": "Caso não seja detectada, realiza um ataque gratuito antes do início do combate."}, {"habilidade": "Veneno Digestivo", "descricao_habilidade": "Além do dano normal da mordida, a vítima deve realizar um Teste de Resistência. Em caso de falha, sofre 3d6 de dano adicional que ignora Armadura."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Arraia',
    'Animal',
    12,
    2,
    '5 M',
    $ATTR${"CON": 12, "FOR": 7, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ferrão Venenoso", "descricao_habilidade": "Realiza um ataque com o ferrão da cauda, causando 1d3 de dano. Após uma hora, a vítima deve realizar um Teste de Resistência. Em caso de falha, sofre 2d6 de dano causado pelo veneno."}, {"habilidade": "Camuflagem", "descricao_habilidade": "Quando permanece no fundo do mar, possui cerca de 80% de camuflagem, equivalente à Invisibilidade em seu ambiente natural."}, {"habilidade": "Natação", "descricao_habilidade": "Pode nadar com deslocamento de 5 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Asa-Assassina',
    'Monstro',
    10,
    1,
    '15 M',
    $ATTR${"CON": 6, "FOR": 6, "DEX": 2, "AGI": 7, "INT": 1, "WILL": 1, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Asas Afiadas", "descricao_habilidade": "Ataca com as asas cortantes, causando 1d10 de dano."}, {"habilidade": "Ataque Furtivo", "descricao_habilidade": "A vítima é surpreendida, a menos que perceba sua aproximação com um Teste de Habilidade -3 ou Habilidade +1 caso possua Sentidos Especiais apropriados."}, {"habilidade": "Vorpal", "descricao_habilidade": "Se obtiver resultado 1 no Teste de Habilidade ao atacar, a vítima deve realizar um Teste de Armadura. Em caso de falha, é decapitada e morre instantaneamente."}, {"habilidade": "Voo", "descricao_habilidade": "Pode voar com deslocamento de 15 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Asa-Negra',
    'Animal',
    7,
    0,
    '25 M',
    $ATTR${"CON": 6, "FOR": 7, "DEX": 5, "AGI": 9, "INT": 3, "WILL": 3, "PER": 22, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Bico", "descricao_habilidade": "Realiza um ataque com o bico, causando 1d3 de dano."}, {"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques com as garras, cada um causando 1d3+1 de dano."}, {"habilidade": "Camuflagem Noturna", "descricao_habilidade": "Sua plumagem negra a torna quase invisível durante a noite."}, {"habilidade": "Voo", "descricao_habilidade": "Pode voar com deslocamento de 25 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Asfixor',
    'Animal',
    25,
    0,
    '',
    $ATTR${"CON": 17, "FOR": 15, "DEX": 0, "AGI": 7, "INT": 2, "WILL": 2, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Abraço Asfixiante", "descricao_habilidade": "Ao cair sobre a vítima ou envolver seu corpo, acerta automaticamente. A criatura sofre 1d6 de dano por rodada, ignorando Armadura."}, {"habilidade": "Constrição", "descricao_habilidade": "Uma vítima aprisionada deve passar em um Teste de Força para conseguir atacar. Mesmo em caso de sucesso, só pode utilizar armas pequenas, causando no máximo 1d6 de dano."}, {"habilidade": "Escudo Vivo", "descricao_habilidade": "Ataques realizados por outras criaturas contra o Asfixor causam metade do dano também à vítima aprisionada."}, {"habilidade": "Camuflagem", "descricao_habilidade": "Pode alterar sua coloração para ficar quase invisível em masmorras abandonadas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Assassino da Savana',
    'Monstro',
    32,
    5,
    '',
    $ATTR${"CON": 22, "FOR": 27, "DEX": 5, "AGI": 16, "INT": 7, "WILL": 7, "PER": 16, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza quatro ataques com as garras, causando 1d6+5 de dano cada."}, {"habilidade": "Mordida", "descricao_habilidade": "Realiza um ataque de mordida causando 2d6 de dano."}, {"habilidade": "Múltiplos Ataques", "descricao_habilidade": "Pode realizar até cinco ataques por turno."}, {"habilidade": "Camuflagem", "descricao_habilidade": "Mistura-se facilmente à vegetação alta da savana, aguardando o momento ideal para atacar."}, {"habilidade": "Velocidade Extrema", "descricao_habilidade": "Em campo aberto pode atingir cerca de 160 km/h, sendo um dos animais mais rápidos existentes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Assustador',
    'Animal',
    35,
    6,
    '',
    $ATTR${"CON": 22, "FOR": 25, "DEX": 5, "AGI": 7, "INT": 3, "WILL": 5, "PER": 10, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pinças", "descricao_habilidade": "Realiza dois ataques com as pinças dianteiras, causando 1d6+4 de dano cada."}, {"habilidade": "Cauda", "descricao_habilidade": "Ataca com a pinça localizada na extremidade da cauda, causando 2d6+4 de dano e alcançando inimigos distantes graças aos Membros Elásticos."}, {"habilidade": "Mordidas", "descricao_habilidade": "Após revelar suas cabeças ocultas, realiza dois ataques de mordida, causando 1d10 de dano cada."}, {"habilidade": "Transformação", "descricao_habilidade": "Ao sofrer pelo menos 1 ponto de dano, revela duas cabeças de dragão escondidas. Nessa forma pode realizar até cinco ataques por turno."}, {"habilidade": "Membros Elásticos", "descricao_habilidade": "Os pescoços e a cauda podem se estender para atingir alvos a longa distância."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Avatar',
    'Espírito',
    75,
    12,
    '',
    $ATTR${"CON": 45, "FOR": 42, "DEX": 32, "AGI": 32, "INT": 32, "WILL": 35, "PER": 32, "CAR": 25}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Arma Divina", "descricao_habilidade": "Empunha uma arma sagrada relacionada ao deus que representa, causando 3d10+10 de dano. A arma possui propriedades especiais como Ataque Especial, Retornável, Sagrada, Veloz e Vorpal, conforme a divindade."}, {"habilidade": "Magias e Rituais Divinos", "descricao_habilidade": "Possui todas as magias, rituais e Pontos de Fé apropriados ao deus representado. Não consome Pontos de Vida ou Pontos de Magia para conjurar magias."}, {"habilidade": "Aura Divina", "descricao_habilidade": "Quando revela sua identidade, todos os clérigos, paladinos e servos da mesma divindade recebem +1 em todos os testes enquanto permanecerem em sua presença."}, {"habilidade": "Milagres", "descricao_habilidade": "Pode curar ferimentos, remover maldições e ressuscitar mortos livremente."}, {"habilidade": "Presença Esmagadora", "descricao_habilidade": "Inimigos da divindade com Resistência baixa ficam paralisados ou fogem por uma hora ao contemplar o avatar. Criaturas mais resistentes podem tentar um Teste de Resistência para ignorar esse efeito."}, {"habilidade": "Identidade Oculta", "descricao_habilidade": "Sua verdadeira natureza não pode ser descoberta por meios mundanos ou mágicos, a menos que o próprio avatar deseje."}, {"habilidade": "Poderes da Divindade", "descricao_habilidade": "Cada avatar possui poderes exclusivos que refletem as características do deus que representa."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Baleia',
    'Animal',
    100,
    5,
    '',
    $ATTR${"CON": 50, "FOR": 60, "DEX": 3, "AGI": 11, "INT": 2, "WILL": 2, "PER": 18, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pancada com o Corpo", "descricao_habilidade": "Golpeia o alvo com todo o peso do corpo, causando 5d6+10 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Banshee',
    'Morto-Vivo',
    30,
    0,
    '',
    $ATTR${"CON": 17, "FOR": 9, "DEX": 13, "AGI": 11, "INT": 13, "WILL": 17, "PER": 16, "CAR": 14}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Grito Estridente", "descricao_habilidade": "Causa 2d6 de dano a todas as criaturas em um raio de 15 metros uma vez a cada três rodadas."}, {"habilidade": "Grito Devastador", "descricao_habilidade": "Uma vez por dia pode emitir um grito que causa 7d6 de dano, ignorando IP, a todas as criaturas em um raio de 20 metros."}, {"habilidade": "Grito de Pânico", "descricao_habilidade": "Seu grito pode provocar medo em um raio de até 1 km. As vítimas realizam o Teste de Resistência com penalidade de -2."}, {"habilidade": "Grito do Coma", "descricao_habilidade": "Pode colocar uma criatura em coma. A vítima realiza um Teste de Resistência; em caso de falha, somente outro grito da própria Banshee pode despertá-la."}, {"habilidade": "Intangibilidade", "descricao_habilidade": "Pode tornar-se intangível por algumas rodadas, permanecendo apenas no plano espiritual."}, {"habilidade": "Levitação", "descricao_habilidade": "Move-se levitando lentamente."}, {"habilidade": "Possessão", "descricao_habilidade": "Pode possuir o corpo de outras criaturas, como outros fantasmas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Basilisco',
    'Monstro',
    30,
    3,
    '',
    $ATTR${"CON": 18, "FOR": 16, "DEX": 3, "AGI": 13, "INT": 4, "WILL": 4, "PER": 12, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Realiza uma mordida causando 1d6 de dano."}, {"habilidade": "Olhar Petrificante", "descricao_habilidade": "Pode petrificar criaturas vivas apenas pelo contato visual. A vítima realiza um Teste de Resistência para evitar o efeito. Cada alvo só pode ser afetado uma vez."}, {"habilidade": "Saliva Ácida", "descricao_habilidade": "Cospe saliva ácida até 8 metros de distância, causando 2d6 de dano. Pode ser utilizada uma vez a cada cinco rodadas."}, {"habilidade": "Corrida sobre a Água", "descricao_habilidade": "Graças às patas membranosas, consegue correr sobre a superfície da água."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Beijo-da-noite',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 0, "DEX": 10, "AGI": 10, "INT": 0, "WILL": 0, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Veneno Mortal", "descricao_habilidade": "A picada não causa dano imediato nem costuma ser percebida. A vítima deve realizar um Teste de Resistência; em caso de falha, morre durante o próximo sono. O veneno pode ser removido por magia de cura ou efeitos semelhantes."}, {"habilidade": "Picada Furtiva", "descricao_habilidade": "Procura frestas em armaduras e regiões desprotegidas do corpo para atacar, ignorando a proteção da armadura."}, {"habilidade": "Camuflagem nas Sombras", "descricao_habilidade": "Em ambientes escuros, apenas criaturas com Sentidos Especiais podem tentar percebê-la através de um Teste Difícil de Percepção."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro do Sol',
    'Monstro',
    2,
    5,
    '',
    $ATTR${"CON": 2, "FOR": 3, "DEX": 1, "AGI": 10, "INT": 0, "WILL": 1, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mandíbulas Poderosas", "descricao_habilidade": "Ataca com suas mandíbulas causando 1d3 de dano. Sua mordida é capaz de cortar madeira e metais pouco resistentes."}, {"habilidade": "Regeneração Solar", "descricao_habilidade": "Recupera seus Pontos de Vida quando exposto à luz."}, {"habilidade": "Hibernação Petrificada", "descricao_habilidade": "Na ausência de alimento ou umidade, transforma-se em uma carapaça petrificada semelhante a uma joia negra, podendo permanecer assim por tempo indefinido."}, {"habilidade": "Sentinela das Tumbas", "descricao_habilidade": "Desperta ao detectar calor, umidade da respiração ou movimentação intensa, atacando invasores automaticamente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro-do-Fogo',
    'Monstro',
    5,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 5, "DEX": 0, "AGI": 10, "INT": 1, "WILL": 1, "PER": 5, "CAR": 1}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Ferrão", "descricao_habilidade": "Ataca utilizando seus ferrões caso seja irritado."}, {"habilidade": "Líquido Inflamável", "descricao_habilidade": "Em casos extremos, expele um líquido inflamável incendiado com o movimento das antenas, causando 2d6 de dano por fogo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro-do-Óleo',
    'Monstro',
    65,
    9,
    '',
    $ATTR${"CON": 42, "FOR": 42, "DEX": 5, "AGI": 12, "INT": 5, "WILL": 10, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mandíbulas", "descricao_habilidade": "Realiza um ataque com suas mandíbulas, causando 3d6+6 de dano físico."}, {"habilidade": "Pisada em Área", "descricao_habilidade": "Realiza uma pisada sobre uma área, causando 1d10 de dano."}, {"habilidade": "Rajada de Ácido Flamejante", "descricao_habilidade": "Até 6 vezes ao dia, pode disparar uma rajada de substância cáustica em até 10m de distância que causa 6d6+6 de dano de fogo/ácido. Uma esquiva reduz o dano à metade. Ignora qualquer proteção ou resistência contra Magia, ignora Reflexão/Deflexão e afeta criaturas vulneráveis apenas à Magia."}, {"habilidade": "Rajada Destruidora Desesperada", "descricao_habilidade": "Em caso de grande perigo, pode disparar uma única rajada concentrada que causa 10d6 de dano de fogo/ácido."}, {"habilidade": "Couraça Cáustica", "descricao_habilidade": "Sua couraça é revestida por um muco composto pela enzima cáustica. Tocar o besouro com a pele desprotegida provoca 2d6 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Brownie',
    'Fada',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Proteção Mágica", "descricao_habilidade": "Pode utilizar Proteção Mágica como habilidade natural, sem gastar Pontos de Vida ou Pontos de Magia. Pode ser usada uma vez por dia com duração máxima de uma hora."}, {"habilidade": "Luz", "descricao_habilidade": "Pode utilizar Luz como habilidade natural, sem gastar Pontos de Vida ou Pontos de Magia. Pode ser usada uma vez por dia com duração máxima de uma hora."}, {"habilidade": "Ilusão Avançada", "descricao_habilidade": "Pode utilizar Ilusão Avançada como habilidade natural, sem gastar Pontos de Vida ou Pontos de Magia. Pode ser usada uma vez por dia com duração máxima de uma hora."}, {"habilidade": "Imagem Turva", "descricao_habilidade": "Pode utilizar Imagem Turva como habilidade natural, sem gastar Pontos de Vida ou Pontos de Magia. Pode ser usada uma vez por dia com duração máxima de uma hora."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Bruxas',
    'Humanoide',
    35,
    5,
    '',
    $ATTR${"CON": 18, "FOR": 20, "DEX": 11, "AGI": 11, "INT": 17, "WILL": 18, "PER": 17, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Adaga Ritualística", "descricao_habilidade": "Realiza um ataque com sua adaga, causando 1d6+6 de dano."}, {"habilidade": "Garras", "descricao_habilidade": "Realiza um ataque com suas garras, causando 1d6+4 de dano físico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Bruxas Fúrias',
    'Humanoide',
    45,
    5,
    '',
    $ATTR${"CON": 28, "FOR": 24, "DEX": 11, "AGI": 11, "INT": 27, "WILL": 22, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Adaga Ritualística", "descricao_habilidade": "Realiza um ataque com sua adaga ritualística, causando 1d6+11 de dano."}, {"habilidade": "Mordida", "descricao_habilidade": "Realiza um ataque de mordida, causando 1d3+4 de dano físico."}, {"habilidade": "Garras Duplas", "descricao_habilidade": "Realiza até dois ataques de garras em uma rodada, causando 1d6+11 de dano por ataque."}, {"habilidade": "Detectar a Verdade", "descricao_habilidade": "Capacidade mística de saber se uma pessoa está falando a verdade."}, {"habilidade": "Ilusão de Jovem", "descricao_habilidade": "Pode transformar-se temporariamente em uma linda jovem para atrair suas vítimas, assumindo Carisma 18 nesta forma."}, {"habilidade": "Leitura de Passado", "descricao_habilidade": "Capacidade de ler o passado de uma pessoa ou de um objeto."}, {"habilidade": "Comunhão com Espíritos", "descricao_habilidade": "Permite falar com espíritos e conversar através de sonhos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Canário-do-Sono',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 3, "AGI": 10, "INT": 2, "WILL": 2, "PER": 15, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Levitação", "descricao_habilidade": "A criatura possui a capacidade de flutuar e se movimentar no ar constantemente."}, {"habilidade": "Canto Adormecedor", "descricao_habilidade": "O canto induz os ouvintes a uma sonolência profunda. Vítimas que ouvirem a canção por mais de 3 turnos e falharem em um teste de Resistência +1 (+10%) caem em um sono mágico por 1 hora, não podendo despertar mesmo se sofrerem dano. Mortos-vivos, constructos, criaturas mágicas, seres não-vivos ou criaturas com Resistência 4 ou Constituição de 5d6 ou mais são imunes."}, {"habilidade": "Alimentação Coletiva", "descricao_habilidade": "Assim que a vítima adormece, o bando pousa para atacá-la. Um bando médio (uma dúzia) causa 1 ponto de dano a cada 10 minutos diretamente nos PVs da vítima, sem direito a absorção por Armadura ou IP. Bandos duas vezes maiores causam 2 pontos a cada 10 minutos, escalando proporcionalmente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Canceronte',
    'Monstro',
    21,
    1,
    '',
    $ATTR${"CON": 14, "FOR": 16, "DEX": 3, "AGI": 7, "INT": 3, "WILL": 3, "PER": 5, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Anfíbio", "descricao_habilidade": "A criatura é capaz de respirar e se mover livremente tanto na água quanto na terra."}, {"habilidade": "Ataque com Garras", "descricao_habilidade": "A criatura possui duas garras e pode realizar até dois ataques por turno utilizando-as. O dano é baseado em sua Força (1d6+2)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Carniceiros',
    'Monstro',
    3,
    0,
    '',
    $ATTR${"CON": 3, "FOR": 3, "DEX": 3, "AGI": 10, "INT": 3, "WILL": 3, "PER": 8, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Levitação", "descricao_habilidade": "A criatura possui a capacidade de flutuar e se movimentar no ar constantemente."}, {"habilidade": "Bicada", "descricao_habilidade": "Ataque físico realizado com o bico, causando 1d2 de dano."}, {"habilidade": "Ataque com Garras", "descricao_habilidade": "Ataque físico complementar realizado com as garras."}, {"habilidade": "Caçador de Mortos-Vivos", "descricao_habilidade": "As garras e o bico da criatura conseguem ferir mortos-vivos normalmente, mesmo aqueles que possuem vulnerabilidade apenas a armas mágicas e Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Carrasco dda Cura',
    'Monstro',
    20,
    2,
    '',
    $ATTR${"CON": 18, "FOR": 18, "DEX": 10, "AGI": 11, "INT": 5, "WILL": 5, "PER": 13, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Membros Elásticos", "descricao_habilidade": "A criatura estica seus membros ou apêndices para realizar ataques à distância."}, {"habilidade": "Chicotada de Tentáculo", "descricao_habilidade": "Ataque realizado através de um tentáculo espinhoso que nasce em sua crista cefálica, funcionando mecanicamente como uma maça-estrela. Causa 1d6+3 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cavalo de Montaria',
    'Animal',
    25,
    0,
    '30 M',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 0, "AGI": 10, "INT": 3, "WILL": 3, "PER": 20, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aceleração", "descricao_habilidade": "A criatura é capaz de aumentar rapidamente sua velocidade de movimentação."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico realizado com as mandíbulas que causa 1d3 de dano."}, {"habilidade": "Coice", "descricao_habilidade": "Ataque físico realizado com os cascos traseiros que causa 2d6+5 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cavalo de Carga',
    'Animal',
    25,
    0,
    '5 M',
    $ATTR${"CON": 30, "FOR": 35, "DEX": 0, "AGI": 6, "INT": 3, "WILL": 3, "PER": 15, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico realizado com as mandíbulas que causa 1d3 de dano."}, {"habilidade": "Coice", "descricao_habilidade": "Ataque físico realizado com os cascos traseiros que causa 2d6+5 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cavalo de Guerra',
    'Animal',
    35,
    0,
    '30 M',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 0, "AGI": 10, "INT": 3, "WILL": 3, "PER": 20, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aceleração", "descricao_habilidade": "A criatura é capaz de aumentar rapidamente sua velocidade de movimentação."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico realizado com as mandíbulas que causa 1d3 de dano."}, {"habilidade": "Coice", "descricao_habilidade": "Ataque físico realizado com os cascos traseiros que causa 2d6+6 de dano."}, {"habilidade": "Combate de Montaria", "descricao_habilidade": "O cavalo é treinado para o combate e pode realizar até dois ataques por turno utilizando os cascos. O cavaleiro não pode atacar no mesmo turno em que o animal faz isso, exceto se possuir perícias próprias e for bem-sucedido nos testes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cavalo-Glacial',
    'Animal',
    32,
    1,
    '',
    $ATTR${"CON": 26, "FOR": 26, "DEX": 3, "AGI": 13, "INT": 5, "WILL": 5, "PER": 14, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Anfíbio", "descricao_habilidade": "A criatura é capaz de se mover e agir com a mesma eficiência tanto em terra firme quanto em ambientes aquáticos."}, {"habilidade": "Ataque com Patas", "descricao_habilidade": "A criatura pode realizar até dois ataques por turno utilizando suas patas dianteiras, infligindo 1d6+4 de dano por impacto."}, {"habilidade": "Prender o Fôlego", "descricao_habilidade": "Sendo um mamífero que necessita de oxigênio, a criatura possui uma capacidade pulmonar adaptada que permite reter o fôlego por até trinta minutos sob a água."}, {"habilidade": "Armadura Extra: Frio/Gelo", "descricao_habilidade": "A espessa camada de gordura sob o couro confere à criatura uma resistência extrema contra o frio e climas glaciais."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cavalo-Marinho',
    'Animal',
    15,
    2,
    '',
    $ATTR${"CON": 12, "FOR": 12, "DEX": 2, "AGI": 14, "INT": 4, "WILL": 5, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aceleração", "descricao_habilidade": "A criatura consegue aumentar subitamente seu ritmo de nado por curtos períodos."}, {"habilidade": "Ataque com Cauda", "descricao_habilidade": "Utiliza sua longa cauda preênsil para desferir chicotadas que causam 1d3+1 de dano físico."}, {"habilidade": "Camuflagem de Recife", "descricao_habilidade": "A criatura é capaz de alterar a coloração de sua pele para mimetizar o ambiente ao seu redor. Quando está em meio a recifes de corais ou plantas submarinas, esta habilidade concede os mesmos benefícios mecânicos de Invisibilidade."}, {"habilidade": "Olhos Independentes", "descricao_habilidade": "Seus olhos saltados movem-se de forma totalmente independente, permitindo observar direções diferentes simultaneamente e ampliando seu campo de visão."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Centauro Caçador',
    'Humanoide',
    18,
    1,
    '',
    $ATTR${"CON": 15, "FOR": 15, "DEX": 11, "AGI": 11, "INT": 11, "WILL": 11, "PER": 11, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Lança", "descricao_habilidade": "Ataque corpo a corpo ou à distância utilizando uma lança, causando 1d10+1 de dano."}, {"habilidade": "Ataques com Patas", "descricao_habilidade": "Pode realizar dois ataques extras por rodada utilizando os cascos, causando 1d6 de dano baseado em Força. Este dano é fixo e não pode ser aumentado por vantagens ou manobras."}, {"habilidade": "Força Inferior", "descricao_habilidade": "Recebe bônus de +1 (+10%) em todos os testes de Força que envolvam a metade inferior do corpo, como empurrar, puxar ou carregar peso (exceto ataques com cascos)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Centauro Líder',
    'Humanoide',
    33,
    3,
    '',
    $ATTR${"CON": 19, "FOR": 19, "DEX": 16, "AGI": 15, "INT": 15, "WILL": 15, "PER": 15, "CAR": 13}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Lança", "descricao_habilidade": "Ataque utilizando uma lança com força aprimorada, causando 1d10+3 de dano."}, {"habilidade": "Ataques com Patas", "descricao_habilidade": "Pode realizar dois ataques extras por rodada utilizando os cascos, causando 1d6+1 de dano baseado em Força. Este dano é fixo e não pode ser aumentado por vantagens ou manobras."}, {"habilidade": "Força Inferior", "descricao_habilidade": "Recebe bônus de +1 (+10%) em todos os testes de Força que envolvam a metade inferior do corpo, como empurrar, puxar ou carregar peso (exceto ataques com cascos)."}, {"habilidade": "Energia Extra I", "descricao_habilidade": "Capacidade mecânica que permite recuperar forças ou estender o fôlego em combate."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Centauro Xamã',
    'Humanoide',
    33,
    3,
    '',
    $ATTR${"CON": 16, "FOR": 15, "DEX": 14, "AGI": 14, "INT": 16, "WILL": 15, "PER": 15, "CAR": 13}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Cajado", "descricao_habilidade": "Ataque utilizando um cajado místico, causando 1d6 de dano."}, {"habilidade": "Ataques com Patas", "descricao_habilidade": "Pode realizar dois ataques extras por rodada utilizando os cascos, causando 1d6+1 de dano baseado em Força. Este dano é fixo e não pode ser aumentado por vantagens ou manobras."}, {"habilidade": "Força Inferior", "descricao_habilidade": "Recebe bônus de +1 (+10%) em todos os testes de Força que envolvam a metade inferior do corpo, como empurrar, puxar ou carregar peso (exceto ataques com cascos)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Centopéia-Gigante',
    'Monstro',
    22,
    3,
    '',
    $ATTR${"CON": 21, "FOR": 21, "DEX": 2, "AGI": 13, "INT": 3, "WILL": 3, "PER": 11, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Venenosa", "descricao_habilidade": "Ataque corpo a corpo que causa dano por Força e injeta veneno. A vítima deve fazer um Teste de Resistência; em caso de falha, sofre mais 1d6 pontos de dano e recebe um redutor de -1 (-10%) em todos os seus testes pelas próximas horas. Se for bem-sucedida no teste, o redutor de -1 dura apenas meia hora."}, {"habilidade": "Golpe com o Corpo", "descricao_habilidade": "Ataque físico utilizado apenas pelos espécimes maiores, causando 2d6 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ceratops',
    'Humanoide',
    35,
    2,
    '',
    $ATTR${"CON": 27, "FOR": 27, "DEX": 7, "AGI": 10, "INT": 10, "WILL": 10, "PER": 10, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Chifres", "descricao_habilidade": "Ataque que causa de 1d10 a 3d10 pontos de dano, variando conforme o tamanho e quantidade de chifres do espécime."}, {"habilidade": "Ataque com Garras", "descricao_habilidade": "Ataque corpo a corpo que causa 1d6 pontos de dano somado ao bônus de Força da criatura."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cocatriz',
    'Monstro',
    10,
    0,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 3, "AGI": 7, "INT": 3, "WILL": 5, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Bicada Petrificante", "descricao_habilidade": "Ataque corpo a corpo com o bico que causa 1 ponto de dano físico (1d3). Se o alvo for uma criatura viva, ele deve ser bem-sucedido em um Teste de Resistência; em caso de falha, é transformado em pedra, sofrendo o mesmo efeito da Magia Petrificação."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cocatriz-Imperador',
    'Monstro',
    25,
    1,
    '',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 3, "AGI": 7, "INT": 5, "WILL": 5, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Bicada Petrificante Maior", "descricao_habilidade": "Ataque corpo a corpo com o bico que causa dano físico (1d3). Se o alvo for uma criatura viva, ele deve ser bem-sucedido em um Teste de Resistência; em caso de falha, é transformado em pedra, sofrendo o mesmo efeito da Magia Petrificação."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Colosso da Ruptura',
    'Monstro',
    62,
    7,
    '',
    $ATTR${"CON": 45, "FOR": 42, "DEX": 0, "AGI": 7, "INT": 4, "WILL": 4, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pisada", "descricao_habilidade": "Ataque físico por esmagamento que afeta criaturas à sua volta de forma acidental, causando 4d6 pontos de dano."}, {"habilidade": "Jato de Ácido", "descricao_habilidade": "Expele um jato corrosivo capaz de atingir até 25 metros de distância e 5 metros de largura na base, causando 10d6 pontos de dano por ácido. Vítimas podem tentar uma esquiva para reduzir o dano à metade. Pode ser usado uma vez a cada cinco turnos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Composognato',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 9, "FOR": 9, "DEX": 5, "AGI": 9, "INT": 4, "WILL": 5, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Bicada ou Mordida", "descricao_habilidade": "Ataque corpo a corpo que causa 1d3 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Composognato Líder',
    'Animal',
    15,
    1,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 8, "AGI": 10, "INT": 5, "WILL": 5, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida do Líder", "descricao_habilidade": "Ataque corpo a corpo aprimorado que causa 1d3+1 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Corcel do Deserto',
    'Monstro',
    25,
    2,
    '30 M',
    $ATTR${"CON": 23, "FOR": 20, "DEX": 3, "AGI": 13, "INT": 3, "WILL": 3, "PER": 11, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Patadas", "descricao_habilidade": "Seus temíveis cascos com garras permitem realizar dois ataques por turno, causando 1d6 de dano baseado em Força."}, {"habilidade": "Absorção de Umidade", "descricao_habilidade": "A criatura nunca precisa beber água em toda a sua vida adulta, absorvendo a umidade necessária diretamente do ar através de numerosas aberturas em seu corpo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Corcel das Trevas',
    'Morto-Vivo',
    10,
    0,
    '30 M',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 0, "AGI": 12, "INT": 5, "WILL": 5, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Cascos", "descricao_habilidade": "Pode realizar dois ataques por turno com os cascos, causando 1d6+5 de dano baseado em Força."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Serpoente-do-Sol',
    'Monstro',
    82,
    7,
    '45 M',
    $ATTR${"CON": 37, "FOR": 37, "DEX": 5, "AGI": 30, "INT": 12, "WILL": 12, "PER": 13, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Venenosa", "descricao_habilidade": "Ataque corpo a corpo com as presas que causa 1d10+10 pontos de dano físico e injeta um poderoso veneno que causa 5d6 pontos de dano adicionais."}, {"habilidade": "Ataque com Cauda", "descricao_habilidade": "Pode realizar um ataque secundário chicoteando o alvo com sua cauda, causando 2d6+10 pontos de dano."}, {"habilidade": "Leitura de Mentes", "descricao_habilidade": "Capacidade mística equivalente a Entender Humanos 6, permitindo ler os pensamentos de alvos próximos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Crocodilo do Pântano',
    'Animal',
    42,
    5,
    '',
    $ATTR${"CON": 30, "FOR": 35, "DEX": 5, "AGI": 13, "INT": 5, "WILL": 5, "PER": 17, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Elemento Surpresa", "descricao_habilidade": "Quando imóvel, o crocodilo é extremamente parecido com um velho tronco de árvore. Notar sua presença exige um Teste Difícil de Percepção (ou Habilidade -3). Caso não seja detectado, ele garante um ataque livre antes do início do combate."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque corpo a corpo com suas mandíbulas que causa 2d6 pontos de dano."}, {"habilidade": "Ataque com Cauda", "descricao_habilidade": "Ataque secundário que chicoteia o alvo, causando 2d6+4 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Crocodilo Marinho',
    'Animal',
    42,
    5,
    '',
    $ATTR${"CON": 40, "FOR": 40, "DEX": 5, "AGI": 13, "INT": 5, "WILL": 5, "PER": 17, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Elemento Surpresa", "descricao_habilidade": "Quando imóvel, o crocodilo é extremamente parecido com um velho tronco de árvore. Notar sua presença exige um Teste Difícil de Percepção (ou Habilidade -3). Caso não seja detectado, ele garante um ataque livre antes do início do combate."}, {"habilidade": "Mordida Marinha", "descricao_habilidade": "Ataque corpo a corpo com mandíbulas poderosas que causa 3d6 pontos de dano."}, {"habilidade": "Ataque com Cauda Marinho", "descricao_habilidade": "Ataque secundário com sua cauda pesada, causando 2d6+9 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fobossuco',
    'Animal',
    42,
    5,
    '',
    $ATTR${"CON": 55, "FOR": 55, "DEX": 3, "AGI": 13, "INT": 5, "WILL": 5, "PER": 17, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Elemento Surpresa", "descricao_habilidade": "Mesmo com proporções gigantescas, quando está imóvel na água confunde-se perfeitamente com o ambiente. Notá-lo exige um Teste Difícil de Percepção (ou Habilidade -3). Caso não seja detectado, ele garante um ataque livre antes do início do combate."}, {"habilidade": "Mordida Devastadora", "descricao_habilidade": "Ataque corpo a corpo esmagador com mandíbulas gigantes, causando 2d6+3 pontos de dano."}, {"habilidade": "Ataque com Cauda Colossal", "descricao_habilidade": "Ataque secundário que varre a área com sua cauda maciça, causando 3d6+15 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Damaru',
    'Animal',
    2,
    0,
    '',
    $ATTR${"CON": 2, "FOR": 2, "DEX": 0, "AGI": 15, "INT": 3, "WILL": 3, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Devorar Construtos", "descricao_habilidade": "O bando é inofensivo contra seres vivos ou mortos-vivos, mas é atraído por personagens Construtos (golens). O cardume ataca uma única vítima de tamanho humano sem necessidade de teste para acertar, causando 1d6 pontos de dano por turno. Nenhuma armadura física ou IP protege contra este dano, exceto defesas geradas por magia (como Proteção Mágica)."}, {"habilidade": "Degradação de Componentes", "descricao_habilidade": "Caso os PVs de um Construto atacado cheguem a zero, cada novo ataque do bando reduz permanentemente 1 ponto de sua Armadura. Se a Armadura zerar, os atributos são degradados na seguinte ordem: Agilidade, Força, e Constituição. O Construto é completamente destruído se todos os atributos zerarem."}, {"habilidade": "Ataques Explosivos", "descricao_habilidade": "Ataques baseados em explosão são capazes de dispersar o bando de damarus com maior facilidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Demônio do Espelho',
    'Espírito',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Cópia Invertida", "descricao_habilidade": "O demônio do espelho replica perfeitamente todas as características, atributos, pontos de vida, armadura, vantagens, desvantagens e poderes da versão original no momento do encontro. É impossível distinguir a cópia do original, mesmo por meios mágicos."}, {"habilidade": "Ataque do Reflexo", "descricao_habilidade": "Ao saltar do espelho, a criatura ataca imediatamente a sua versão original, buscando deliberadamente causar confusão para que os companheiros do alvo não consigam discernir quem é a criatura real."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Demônio da Lama',
    'Espírito',
    1,
    3,
    '',
    $ATTR${"CON": 20, "FOR": 20, "DEX": 5, "AGI": 7, "INT": 3, "WILL": 3, "PER": 7, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Força", "descricao_habilidade": "Ataque corpo a corpo que causa 3d6 somado ao bônus de Força em dano de esmagamento."}, {"habilidade": "Bola de Lama", "descricao_habilidade": "Ataque à distância que causa 1d6 de dano por contusão e ativa o efeito de paralisia, imobilizando o alvo por alguns instantes."}, {"habilidade": "Sufocamento por Sucção", "descricao_habilidade": "Sempre que o demônio acerta um ataque de Força, a vítima deve ser bem-sucedida em um Teste de Força para não ficar presa na lama de seu corpo. Um novo teste é permitido por turno. Se falhar em dois testes seguidos, a vítima é sugada para o interior do monstro e começa a sufocar."}, {"habilidade": "Amálgama Demôniaca", "descricao_habilidade": "Contra inimigos poderosos, os demônios da lama podem se fundir. Cada demônio adicional além do primeiro concede um bônus cumulativo de +3 em Força, Constituição e Força de Vontade, permitindo que a criatura resultante lance mais bolas de lama por rodada."}, {"habilidade": "Reconstituição", "descricao_habilidade": "Os demônios jamais podem ser destruídos de forma definitiva. Quando derrotados, eles se dissolvem completamente no ambiente e refazem seu corpo após 1d horas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Demônio da Mirage',
    'Espírito',
    7,
    0,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 2, "AGI": 7, "INT": 14, "WILL": 17, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ilusões Inatas", "descricao_habilidade": "O demônio é capaz de conjurar e manter os efeitos equivalentes às magias Ilusão, Ilusão Avançada, Ilusão Total e Invisibilidade como poderes naturais, sem qualquer custo de pontos de vida ou de energia mística."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Demônio das Sombras',
    'Espírito',
    1,
    3,
    '',
    $ATTR${"CON": 20, "FOR": 20, "DEX": 5, "AGI": 7, "INT": 3, "WILL": 3, "PER": 7, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque Sombrio", "descricao_habilidade": "Ataque corpo a corpo que causa 3d6 somado ao bônus de Força em dano físico."}, {"habilidade": "Disparo de Projétil", "descricao_habilidade": "Ataque à distância capaz de causar 1d6 de dano e induzir paralisia no alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Demônio da Ruptura',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aura de Loucura", "descricao_habilidade": "Ver um ou mais Demônios da Ruptura pela primeira vez provoca efeitos mentalmente perturbadores na inteligência de criaturas nativas, podendo induzir à loucura crônica devido à incapacidade da mente de aceitar a existência de tais seres."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Devorador do Deserto',
    'Monstro',
    55,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 47, "DEX": 0, "AGI": 0, "INT": 4, "WILL": 5, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Fosso Escorregadio", "descricao_habilidade": "As paredes da boca cônica do devorador são cobertas por uma secreção escorregadia e espinhos voltados para dentro, impondo um redutor de -3 (-15%) em qualquer teste de Habilidade ou de Perícias para escalar a superfície."}, {"habilidade": "Ataque de Tentáculos", "descricao_habilidade": "Movimentações dentro do fosso alertam a criatura, provocando a saída de 2d6 tentáculos. Cada tentáculo possui Força 1, Habilidade 4, Resistência 1 e Armadura 1. Eles não causam dano, mas tentam agarrar a vítima para puxá-la ao centro. Quando mais de um tentáculo acerta o mesmo alvo, sua Força é cumulativa (ex: 4 acertos significam Força 4). Para não ser arrastada, a vítima deve vencer um Teste de Força com redutor igual à Força conjugada dos tentáculos que a prendem."}, {"habilidade": "Mandíbulas Verdadeiras", "descricao_habilidade": "Caso a vítima ofereça muita resistência, o devorador emerge uma coroa de dentes sobre um pescoço muscular flexível. Um ataque bem-sucedido provoca 3d6 pontos de dano e contribui com Força 3 para arrastar a vítima."}, {"habilidade": "Bolsa do Suco Digestivo", "descricao_habilidade": "Qualquer criatura engolida viva submerge em um suco digestivo fortemente paralisante, exigindo um Teste de Resistência por turno. Se paralisada, a vítima sofre a perda de 1 PV por turno durante a digestão."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Devorador de Ouro',
    'Monstro',
    27,
    5,
    '',
    $ATTR${"CON": 14, "FOR": 14, "DEX": 5, "AGI": 15, "INT": 2, "WILL": 2, "PER": 16, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Garras e Mordida", "descricao_habilidade": "O devorador realiza ataques contra um mesmo alvo utilizando suas armas naturais: uma mordida que causa 1d6 de dano e garras que causam 1d6+2 de dano."}, {"habilidade": "Fúria Metálica e Ataque Múltiplo", "descricao_habilidade": "A criatura pode realizar múltiplos ataques extras no mesmo turno contra o mesmo alvo. Ela continua atacando até errar um Teste de Habilidade ou atingir o limite máximo de nove ataques (sendo uma mordida e oito garras) em uma única rodada."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Diabo-da-guerra',
    'Monstro',
    17,
    1,
    '',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 5, "AGI": 20, "INT": 3, "WILL": 3, "PER": 21, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Garras e Mordida", "descricao_habilidade": "A criatura coordena seus ataques naturais realizando até três investidas por turno: duas garras que causam 1d6+1 de dano cada e uma mordida que causa 1d3 de dano."}, {"habilidade": "Fúria", "descricao_habilidade": "O diabo-da-guerra pode entrar em um estado de fúria em combate, aumentando sua ferocidade e ímpeto de ataque."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dimmak',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 45, "FOR": 30, "DEX": 15, "AGI": 15, "INT": 20, "WILL": 20, "PER": 24, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Toque da Morte (Desintegração)", "descricao_habilidade": "Qualquer ataque físico bem-sucedido realizado pelo Dimmak desintegra completamente a vítima, sem direito a testes para resistir. Da mesma forma, tudo o que toca a criatura é destruído: armas comuns ou mágicas utilizadas contra ela desaparecem instantaneamente, e ataques desarmados fazem o atacante sumir em uma névoa luminosa."}, {"habilidade": "Nulidade Mística", "descricao_habilidade": "O Dimmak ignora completamente as leis naturais e mágicas do mundo. Defesas mágicas são ignoradas por seus ataques, e armas, armaduras ou os mais poderosos artefatos mágicos perdem suas propriedades e não funcionam contra ele."}, {"habilidade": "Levitação", "descricao_habilidade": "A criatura flutua estaticamente a poucos centímetros do solo de forma constante."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dinonico',
    'Monstro',
    25,
    1,
    '',
    $ATTR${"CON": 21, "FOR": 21, "DEX": 7, "AGI": 24, "INT": 3, "WILL": 5, "PER": 21, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Garras e Mordida", "descricao_habilidade": "A criatura realiza até três ataques normais por rodada, sendo duas garras dianteiras que causam 1d10+3 de dano cada e uma mordida que causa 1d6 de dano."}, {"habilidade": "Salto Obliterador", "descricao_habilidade": "O dinonico pode pular sobre presas de grande porte para prendê-las com os dentes e garras dianteiras. Uma vez preso à presa, ele rasga o alvo utilizando as patas traseiras, realizando dois ataques automáticos por rodada (sem necessidade de testes para acertar), onde cada garra traseira causa dano de Força+2d6. Desalojar o monstro exige que a vítima vença um Teste de Força."}, {"habilidade": "Chute de Reação", "descricao_habilidade": "Contra oponentes de tamanho menor (como humanos), a criatura consegue se apoiar em uma única perna para chutar com a outra. Qualquer alvo posicionado diante do dinonico pode receber este chute sem que a ação conte para o limite de ataques do turno."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dionys',
    'Monstro',
    27,
    4,
    '',
    $ATTR${"CON": 20, "FOR": 24, "DEX": 0, "AGI": 10, "INT": 0, "WILL": 0, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Folhas Mandíbulas (Armadilha)", "descricao_habilidade": "Quando uma criatura pisa sobre a planta, as folhas se fecham rapidamente. A vítima deve ser bem-sucedida em um Teste de Agilidade para evitar ser apanhada e presa."}, {"habilidade": "Esmagamento e Digestão", "descricao_habilidade": "A criatura realiza um ataque automático por rodada contra alvos aprisionados por suas folhas, simulando uma mordida contínua. Este ataque causa 1d6 pontos de dano por esmagamento a cada rodada, ignorando a Armadura do alvo. A dionys não realiza ações de combate convencionais e não pode se defender, focando-se apenas em manter a presa presa até ser totalmente digerida."}, {"habilidade": "Restrição de Combate Interno", "descricao_habilidade": "Uma vítima aprisionada dentro da planta só consegue desferir ataques se for bem-sucedida em um Teste de Força. Mesmo obtendo sucesso, ela só poderá utilizar armas pequenas (como adagas e espadas curtas), limitando o dano máximo dessas armas a 1d6 somado ao bônus de Força da própria vítima."}, {"habilidade": "Dano Compartilhado", "descricao_habilidade": "Caso outros personagens ataquem a dionys pelo lado de fora enquanto ela mantém uma presa em seu interior, metade de todo o dano provocado à planta é transferido e sofrido diretamente pela vítima aprisionada."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Bicéfalo',
    'Monstro',
    47,
    8,
    '',
    $ATTR${"CON": 40, "FOR": 46, "DEX": 10, "AGI": 17, "INT": 25, "WILL": 20, "PER": 20, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Sopro Duplo Dracônico", "descricao_habilidade": "Por possuir duas cabeças, o bicéfalo pode usar o sopro de dragão duas vezes na mesma rodada (ex: uma rajada de veneno e uma de ácido, referente às cabeças Verde e Preta)."}, {"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar múltiplos ataques por turno com suas garras (dano por Força) e mordidas de ambas as cabeças."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus, mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Branco',
    'Monstro',
    47,
    8,
    '',
    $ATTR${"CON": 40, "FOR": 46, "DEX": 10, "AGI": 17, "INT": 25, "WILL": 0, "PER": 20, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Bafo de Gelo)", "descricao_habilidade": "Dispara uma rajada contínua de material congelante. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). Alvos que passem em um teste de esquiva reduzem o dano à metade. Afeta criaturas imunes a danos não-mágicos, mas ignora reflexão, deflexão ou qualquer proteção contra magia mística."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo voar sem asas), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Negro',
    'Monstro',
    52,
    9,
    '',
    $ATTR${"CON": 45, "FOR": 43, "DEX": 12, "AGI": 19, "INT": 26, "WILL": 0, "PER": 24, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Bafo de Veneno)", "descricao_habilidade": "Dispara uma rajada contínua de material tóxico e corrosivo. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). Alvos que passem em um teste de esquiva reduzem o dano à metade. Afeta criaturas imunes a danos não-mágicos, mas ignora reflexão, deflexão ou qualquer proteção contra magia mística."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo voar sem asas), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Verde',
    'Monstro',
    57,
    9,
    '',
    $ATTR${"CON": 50, "FOR": 50, "DEX": 14, "AGI": 25, "INT": 21, "WILL": 0, "PER": 27, "CAR": 12}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Bafo de Ácido)", "descricao_habilidade": "Dispara uma rajada de material cáustico destrutivo. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). O composto químico continua corroendo as vítimas por duas rodadas adicionais após o impacto inicial, gerando dano persistente por turno. Uma esquiva bem-sucedida reduz o dano inicial à metade. Ignora proteções mágicas, reflexão ou deflexão."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo voar sem asas), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Vermelho',
    'Monstro',
    72,
    12,
    '',
    $ATTR${"CON": 50, "FOR": 50, "DEX": 16, "AGI": 25, "INT": 31, "WILL": 0, "PER": 27, "CAR": 12}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Bafo de Fogo)", "descricao_habilidade": "Dispara uma devastadora rajada contínua de chamas. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). Uma esquiva bem-sucedida reduz o dano à metade. Afeta alvos vulneráveis apenas a magia, mas ignora resistências a magia mística, reflexão ou deflexão."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo voar sem asas), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Azul',
    'Monstro',
    57,
    7,
    '',
    $ATTR${"CON": 45, "FOR": 45, "DEX": 14, "AGI": 25, "INT": 21, "WILL": 0, "PER": 27, "CAR": 12}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Relâmpago)", "descricao_habilidade": "Dispara uma rajada contínua de pura eletricidade destrutiva pela boca. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). Alvos que passem em uma esquiva reduzem o dano à metade. Ignora quaisquer defesas mágicas, reflexão ou deflexão."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo voar sem asas), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão Marinho',
    'Monstro',
    72,
    10,
    '',
    $ATTR${"CON": 60, "FOR": 55, "DEX": 10, "AGI": 19, "INT": 20, "WILL": 0, "PER": 19, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão pode realizar até três ataques por turno: duas garras (dano por Força) e uma mordida (Força + 2d6)."}, {"habilidade": "Sopro Dracônico (Rajada d'Água)", "descricao_habilidade": "Expele um poderoso jato pressurizado elemental. Usando Tiro Múltiplo, afeta vários alvos diferentes por turno (acerto automático no primeiro, testes de Agilidade sucessivos para os seguintes até errar). Uma esquiva reduz o dano à metade. Ignora proteções contra magia mística, reflexão ou deflexão."}, {"habilidade": "Metamorfose Humana", "descricao_habilidade": "Capacidade de assumir a forma de um humano ou semi-humano. Mantém os mesmos atributos, vantagens e focus (podendo nadar/voar), mas perde o acesso ao sopro e aos ataques naturais."}, {"habilidade": "Magia Natas", "descricao_habilidade": "Pode conjurar a magia Pânico como uma habilidade natural sem gastar Pontos de Vida ou de Magia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão da Terra',
    'Monstro',
    57,
    8,
    '',
    $ATTR${"CON": 42, "FOR": 42, "DEX": 16, "AGI": 25, "INT": 27, "WILL": 30, "PER": 22, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e flutuar livremente pelo ar, mesmo sem possuir asas."}, {"habilidade": "Forma Humana", "descricao_habilidade": "Capacidade natural de se transformar em uma forma humana ou semi-humana para interagir com humanoides ou viajar incógnito, retendo seus atributos e vantagens (exceto ataques draconianos e sopro)."}, {"habilidade": "Ataques Draconianos", "descricao_habilidade": "Quando não utiliza sua arma de sopro, pode realizar até três ataques por turno: duas garras (causam dano baseado em Força - 1d6) e uma mordida (causa dano baseado em Força + 1d6)."}, {"habilidade": "Ataque Base de Cauda", "descricao_habilidade": "Ataque físico realizado com a cauda longa e musculosa (90/60, causando 3d6+12 de dano)."}, {"habilidade": "Sopro Dracônico", "descricao_habilidade": "Pode descarregar uma rajada mística cáustica e elemental de ácido por sua bocarra. O acerto é automático no primeiro alvo; para cada alvo seguinte atingido na varredura contínua, exige-se um teste de Agilidade bem-sucedido até falhar. Uma esquiva reduz o dano à metade. Afeta criaturas vulneráveis apenas a magia, ignora proteções ou resistências mágicas e não pode ser refletido ou defletido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão do Ar',
    'Monstro',
    60,
    9,
    '',
    $ATTR${"CON": 42, "FOR": 42, "DEX": 16, "AGI": 25, "INT": 27, "WILL": 30, "PER": 22, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e flutuar livremente pelo ar, mesmo sem possuir asas."}, {"habilidade": "Forma Humana", "descricao_habilidade": "Capacidade natural de se transformar em uma forma humana ou semi-humana para interagir com humanoides ou viajar incógnito, retendo seus atributos e vantagens (exceto ataques draconianos e sopro)."}, {"habilidade": "Ataques Draconianos", "descricao_habilidade": "Quando não utiliza sua arma de sopro, pode realizar até três ataques por turno: duas garras (causam dano baseado em Força - 1d6) e uma mordida (causa dano baseado em Força + 1d6)."}, {"habilidade": "Ataque Base de Cauda", "descricao_habilidade": "Ataque físico realizado com a cauda longa e musculosa (90/60, causando 3d6+11 de dano)."}, {"habilidade": "Sopro Dracônico", "descricao_habilidade": "Pode descarregar uma rajada mística e elemental de relâmpagos por sua bocarra. O acerto é automático no primeiro alvo; para cada alvo seguinte atingido na varredura contínua, exige-se um teste de Agilidade bem-sucedido até falhar. Uma esquiva reduz o dano à metade. Afeta criaturas vulneráveis apenas a magia, ignora proteções ou resistências mágicas e não pode ser refletido ou defletido."}, {"habilidade": "Conjurar Relampagos", "descricao_habilidade": "Pode invocar rajadas de relâmpagos diretamente sobre oponentes até 5 vezes ao dia, descarregando 10d6+6 pontos de dano por eletricidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão do Vácuo',
    'Monstro',
    85,
    14,
    '',
    $ATTR${"CON": 57, "FOR": 57, "DEX": 21, "AGI": 17, "INT": 25, "WILL": 25, "PER": 22, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e flutuar livremente pelo ar, mesmo sem possuir asas."}, {"habilidade": "Forma Humana", "descricao_habilidade": "Capacidade natural de se transformar em uma forma humana ou semi-humana para interagir com humanoides ou viajar incógnito, retendo seus atributos e vantagens (exceto ataques draconianos e sopro)."}, {"habilidade": "Ataques Draconianos", "descricao_habilidade": "Quando não utiliza sua arma de sopro, pode realizar até três ataques por turno: duas garras (causam dano baseado em Força - 1d6) e uma mordida (causa dano baseado em Força + 1d6)."}, {"habilidade": "Ataque Base de Cauda", "descricao_habilidade": "Ataque físico realizado com a cauda longa e musculosa (90/60, causando 4d6+12 de dano)."}, {"habilidade": "Sopro Dracônico", "descricao_habilidade": "Pode descarregar uma rajada mística elemental pura de Luz ou Trevas por sua bocarra. O acerto é automático no primeiro alvo; para cada alvo seguinte atingido na varredura contínua, exige-se um teste de Agilidade bem-sucedido até falhar. Uma esquiva reduz o dano à metade. Afeta criaturas vulneráveis apenas a magia, ignora proteções ou resistências mágicas e não pode ser refletido ou defletido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão da Água',
    'Monstro',
    70,
    10,
    '',
    $ATTR${"CON": 52, "FOR": 52, "DEX": 16, "AGI": 21, "INT": 27, "WILL": 27, "PER": 22, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e flutuar livremente pelo ar, mesmo sem possuir asas."}, {"habilidade": "Forma Humana", "descricao_habilidade": "Capacidade natural de se transformar em uma forma humana ou semi-humana para interagir com humanoides ou viajar incógnito, retendo seus atributos e vantagens (exceto ataques draconianos e sopro)."}, {"habilidade": "Ataques Draconianos", "descricao_habilidade": "Quando não utiliza sua arma de sopro, pode realizar até três ataques por turno: duas garras (causam dano baseado em Força - 1d6) e uma mordida (causa dano baseado em Força + 1d6)."}, {"habilidade": "Ataque Base de Cauda", "descricao_habilidade": "Ataque físico realizado com a cauda longa e musculosa (90/60, causando 3d6+11 de dano)."}, {"habilidade": "Sopro Dracônico", "descricao_habilidade": "Pode descarregar uma rajada mística e torrencial de água por sua bocarra. O acerto é automático no primeiro alvo; para cada alvo seguinte atingido na varredura contínua, exige-se um teste de Agilidade bem-sucedido até falhar. Uma esquiva reduz o dano à metade. Afeta criaturas vulneráveis apenas a magia, ignora proteções ou resistências mágicas e não pode ser refletido ou defletido."}, {"habilidade": "Comando Marinho", "descricao_habilidade": "Capacidade natural de controlar mentalmente e comandar de forma absoluta qualquer tipo de peixe, crustáceo ou criatura marinha localizada em um raio de até 100 metros."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão do Fogo',
    'Monstro',
    70,
    10,
    '',
    $ATTR${"CON": 57, "FOR": 57, "DEX": 21, "AGI": 17, "INT": 25, "WILL": 25, "PER": 22, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e flutuar livremente pelo ar, mesmo sem possuir asas."}, {"habilidade": "Forma Humana", "descricao_habilidade": "Capacidade natural de se transformar em uma forma humana ou semi-humana para interagir com humanoides ou viajar incógnito, retendo seus atributos e vantagens (exceto ataques draconianos e sopro)."}, {"habilidade": "Ataques Draconianos", "descricao_habilidade": "Quando não utiliza sua arma de sopro, pode realizar até três ataques por turno: duas garras (causam dano baseado em Força - 1d6) e uma mordida (causa dano baseado em Força + 1d6)."}, {"habilidade": "Ataque Base de Cauda", "descricao_habilidade": "Ataque físico realizado com a cauda longa e musculosa (90/60, causando 3d6+11 de dano)."}, {"habilidade": "Sopro Dracônico", "descricao_habilidade": "Pode descarregar uma rajada mística e devastadora de chamas por sua bocarra. O acerto é automático no primeiro alvo; para cada alvo seguinte atingido na varredura contínua, exige-se um teste de Agilidade bem-sucedido até falhar. Uma esquiva reduz o dano à metade. Afeta criaturas vulneráveis apenas a magia, ignora proteções ou resistências mágicas e não pode ser refletido ou defletido."}, {"habilidade": "Cone Flamejante", "descricao_habilidade": "Até 10 vezes ao dia, pode expelir um poderoso Bafo de Fogo em formato de cone com 20m de comprimento (5m de largura na base e 10m no final), infligindo 10d10+6 pontos de dano por fogo em todas as criaturas na área."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão-do-Deserto',
    'Monstro',
    200,
    25,
    '',
    $ATTR${"CON": 90, "FOR": 80, "DEX": 12, "AGI": 12, "INT": 20, "WILL": 20, "PER": 24, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida em Área", "descricao_habilidade": "Ataque realizado com a mandíbula colossal por toda uma área, cobrindo o alcance de seu pescoço flexível. Causa 10d6+20 pontos de dano por Força."}, {"habilidade": "Garras", "descricao_habilidade": "Ataques de garras padrão de dragão. Duas garras que causam dano baseado em Força (80)."}, {"habilidade": "Abocanhar e Engolir", "descricao_habilidade": "Caso a vítima sofra mais de 20 pontos de dano em um único ataque de mordida (após a redução do IP), ela é imediatamente engolida viva. O sistema digestivo interno causa 2d6 pontos de dano automático por turno (sem direito a absorção por IP/Armadura) até a morte do alvo. A vítima só pode ser resgatada por Teleporte ou meios similares."}, {"habilidade": "Bafo de Ar Quente", "descricao_habilidade": "Projeta um jato de areia escaldante em forma de leque tão amplo que atinge todos os alvos diante de sua boca, exceto oponentes posicionados diretamente atrás de sua cabeça. Não exige teste para acertar, esquivas bem-sucedidas reduzem o dano à metade, afeta alvos vulneráveis apenas a magia, ignora Deflexão, Reflexão e proteções mágicas. Causa 10d10+20 pontos de dano e reduz permanentemente o IP do alvo em 1 ponto para cada 10 pontos de dano sofridos. Limitação: Pode ser usado até 3 vezes ao dia."}, {"habilidade": "Retirada Subterrânea", "descricao_habilidade": "Os 200 PVs representam apenas a porção exposta de seu corpo. Ao ser reduzido a 0 PVs, o dragão se enterra completamente na areia para se refugiar e se curar, retornando ao cenário após 1d6+2 dias."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragoas-Caçadoras',
    'Monstro',
    25,
    2,
    '',
    $ATTR${"CON": 20, "FOR": 20, "DEX": 12, "AGI": 15, "INT": 12, "WILL": 12, "PER": 10, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Arma", "descricao_habilidade": "Realiza um ataque por turno utilizando seu armamento, causando dano baseado na arma equipada."}, {"habilidade": "Movimentação Arbórea", "descricao_habilidade": "Capacidade biológica e adaptativa que permite às caçadoras passar a vida inteira habitando e movendo-se com extrema rapidez, agilidade e graça pelas árvores, raramente descendo ao solo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragonetes',
    'Fada',
    15,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 7, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 10, "PER": 10, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Arma", "descricao_habilidade": "Realiza um ataque por turno utilizando suas garras ou mordida, causando dano baseado em sua Força."}, {"habilidade": "Sopro Elemental", "descricao_habilidade": "Dispara uma lufada mágica baseada em Fogo, Água, Luz ou Ar. Causa 1d6 pontos de dano elemental ao alvo."}, {"habilidade": "Capacidade de Conjuração", "descricao_habilidade": "Aptidão mística inata que permite a alguns indivíduos da espécie conjurar feitiços e magias utilitárias baseadas em Fogo, Água, Ar e Luz, além de ilusões e invisibilidade para pregar peças. Nunca são capazes de conjurar magias puras de ataque."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dríade',
    'Fada',
    17,
    2,
    '',
    $ATTR${"CON": 19, "FOR": 17, "DEX": 11, "AGI": 11, "INT": 11, "WILL": 11, "PER": 11, "CAR": 11}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Laço da Árvore-Irmã", "descricao_habilidade": "Sua vida está vinculada a uma árvore antiga específica. A dríade é imortal enquanto sua Árvore-irmã estiver intacta. Ao ser reduzida a 0 PVs, seu corpo se dissolve completamente e ela renasce aos pés de sua árvore protetora após uma semana."}, {"habilidade": "Constrição Vegetal (Paralisia)", "descricao_habilidade": "Habilidade de controlar as plantas ao seu redor, manifestando cipós e raízes do solo para imobilizar ou paralisar oponentes e alvos indesejados."}, {"habilidade": "Canto da Sereia Inato", "descricao_habilidade": "Capacidade mística natural de utilizar o feitiço Canto da Sereia de forma ilimitada, sem qualquer custo de Pontos de Vida ou de Magia, para encantar e atrair viajantes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Doppleganger',
    'Humanoide',
    20,
    1,
    '',
    $ATTR${"CON": 19, "FOR": 19, "DEX": 11, "AGI": 14, "INT": 11, "WILL": 11, "PER": 11, "CAR": 11}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Briga", "descricao_habilidade": "Realiza um ataque desarmado por rodada com bônus de combate (+60/+60), desferindo um soco ou golpe corporal que causa 1d6 + bônus de Força em pontos de dano."}, {"habilidade": "Mimetismo Humanóide Parcial", "descricao_habilidade": "Caso consiga apenas ver e ouvir o alvo, o doppleganger cria uma cópia física com 95% de perfeição. A transformação é física e real (não-ilusória), enganando até Sentidos Especiais. Contudo, nesta cópia parcial, ele não herda as memórias, habilidades, características básicas ou poderes especiais do alvo (ex: se o alvo tiver asas, o duplo terá as asas visualmente mas não poderá usá-las)."}, {"habilidade": "Mimetismo Humanóide Total", "descricao_habilidade": "Ao focar e interagir profundamente com o alvo, o doppleganger realiza uma cópia total, absorvendo e trocando de mentes, memórias e copiando perfeitamente as características e habilidades do indivíduo. Restrições: Só pode assumir formas humanóides com tamanho entre um halfling e um ogre. É impossível copiar totalmente mortos-vivos, construtos, dragões/meio-dragões, elementais, invertebrados (como Demônios da Ruptura) e o povo-fada (sprites, dríades, nereidas e ninfas), embora ainda possa fazer cópias parciais deles."}, {"habilidade": "Reconhecimento Inato", "descricao_habilidade": "Uma percepção biológica e mística absoluta que garante que um doppleganger sempre consiga reconhecer instantaneamente outro doppleganger, independentemente da forma ou disfarce que ambos estejam utilizando."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Elefante da Savana',
    'Animal',
    62,
    4,
    '',
    $ATTR${"CON": 42, "FOR": 42, "DEX": 10, "AGI": 5, "INT": 3, "WILL": 5, "PER": 12, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Presas", "descricao_habilidade": "Escolha de ataque terrestre por turno utilizando suas longas presas de marfim, infligindo 1d6+3 pontos de dano físico baseados em sua Força."}, {"habilidade": "Pisotear com Patas Dianteiras", "descricao_habilidade": "Alternativa de ataque terrestre onde desfere dois golpes rápidos por turno usando as patas frontais, causando dano bruto baseado puramente em sua Força (42) a cada impacto."}, {"habilidade": "Sopro de Tromba d'Água", "descricao_habilidade": "Quando submerso ou em contato direto com corpos d'água, o elefante pode aspirar o líquido e disparar jatos pressurizados através de sua tromba, atuando como um ataque de elemental de água."}, {"habilidade": "Destreza da Tromba", "descricao_habilidade": "Sua tromba possui uma musculatura extremamente forte e habilidosa, permitindo-lhe manipular objetos e realizar quase as mesmas façanhas funcionais de uma mão humana."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mastodonte',
    'Animal',
    62,
    4,
    '',
    $ATTR${"CON": 45, "FOR": 45, "DEX": 12, "AGI": 5, "INT": 3, "WILL": 5, "PER": 12, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Presas", "descricao_habilidade": "Escolha de ataque terrestre por turno utilizando suas presas ancestrais, infligindo 1d6+7 pontos de dano físico impulsionados por sua Força avantajada."}, {"habilidade": "Pisotear com Patas Dianteiras", "descricao_habilidade": "Alternativa de ataque terrestre onde desfere dois impactos pesados por turno usando as patas frontais, causando dano bruto baseado puramente em sua Força (45) a cada golpe."}, {"habilidade": "Sopro de Tromba d'Água", "descricao_habilidade": "Quando em ambiente aquático, pode usar sua tromba para disparar rajadas pressurizadas de água, atuando como um ataque elemental."}, {"habilidade": "Destreza da Tromba", "descricao_habilidade": "Sua tromba preênsil de alta precisão é extremamente forte, permitindo-lhe interagir com o ambiente e manipular objetos com facilidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mamute',
    'Animal',
    62,
    5,
    '',
    $ATTR${"CON": 47, "FOR": 47, "DEX": 12, "AGI": 5, "INT": 3, "WILL": 5, "PER": 12, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Presas Devastadoras", "descricao_habilidade": "Escolha de ataque terrestre por turno utilizando suas gigantescas presas curvadas, infligindo 2d6+7 pontos de dano esmagador."}, {"habilidade": "Pisotear com Patas Dianteiras", "descricao_habilidade": "Alternativa de ataque terrestre onde ergue seu peso colossal para desferir dois pisoteios por turno com as patas frontais, causando dano bruto baseado em sua Força (47) a cada impacto."}, {"habilidade": "Sopro de Tromba d'Água", "descricao_habilidade": "Caso esteja junto a fontes de água, pode absorver o líquido e projetar jatos de alta pressão com a tromba, operando como um ataque a distânica."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Elemental*',
    'Construto',
    10,
    0,
    '10 M',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 10, "PER": 10, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Corpo Elemental", "descricao_habilidade": "Possui permanentemente as habilidades da magia Corpo Elemental do seu respectivo elemento, sem limite de tempo ou gasto de PMs."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Elfo',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Tradição em Armas Élficas", "descricao_habilidade": "Devido ao treinamento ancestral e orgulho cultural de sua linhagem, recebe um bônus mecânico de +2 no dano total sempre que utilizar arcos ou espadas longas em combate."}, {"habilidade": "Visão na Penumbra", "descricao_habilidade": "Capacidade biológica de enxergar com perfeição no escuro, desde que haja uma iluminação mínima ou fresta de luz no ambiente; não funciona na escuridão total mística ou absoluta."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Meio-Elfo',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão na Penumbra Herdada", "descricao_habilidade": "Capacidade de enxergar perfeitamente em ambientes de baixa luminosidade, desde que haja uma fonte mínima de luz disponível."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Elfo-do-Céu',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo Ininterrupto", "descricao_habilidade": "Como herança biológica do seu ancestral dragão azul, a criatura é capaz de voar continuamente por quanto tempo desejar, sem sofrer de exaustão ou precisar de parar para descansar. Possui a incrível aptidão de dormir enquanto se mantém em voo."}, {"habilidade": "Visão na Penumbra Herdada", "descricao_habilidade": "Capacidade racial de enxergar com total perfeição em ambientes escuros, necessitando de uma iluminação mínima disponível; falha se for colocada em escuridão mística ou total."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Elfo-do-Mar',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Sonar Subaquático", "descricao_habilidade": "Habilidade sensorial ativa que funciona exclusivamente debaixo de água, emitindo ondas sonoras capazes de mapear e detetar alvos e arredores num alcance de até 120 metros."}, {"habilidade": "Metamorfose Marinha", "descricao_habilidade": "Poder místico inato que permite ao elfo transformar-se fisicamente numa criatura marinha comum (como um golfinho ou lontra-marinha) até 3 vezes por dia. Na forma animal, ganha as suas habilidades biológicas, mas fica impedido de conjurar magias. Funciona apenas sob a água; se sair para a superfície na forma animal, não conseguirá reverter para o seu estado normal."}, {"habilidade": "Dependência de Água", "descricao_habilidade": "Viver em terra firme expõe o seu organismo a uma imensa dor e debilitação constante. Para anular os danos e a degeneração do corpo murcho, a criatura precisa de mergulhar em água (doce ou salgada) pelo menos uma vez a cada dois dias. Um mergulho de 15 minutos em água salgada restaura completamente a sua saúde."}, {"habilidade": "Reconhecimento de Espécie", "descricao_habilidade": "Percepção absoluta que garante que um elfo-do-mar seja sempre capaz de reconhecer instantaneamente outro membro da sua raça, independentemente da forma animal que este esteja a adotar no momento."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Enfermeiras',
    'Animal',
    3,
    0,
    '',
    $ATTR${"CON": 5, "FOR": 3, "DEX": 1, "AGI": 5, "INT": 1, "WILL": 1, "PER": 10, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Secreção Cicatrizante", "descricao_habilidade": "Capacidade biológica de secretar sobre ferimentos uma enzima com propriedades altamente desinfetantes e cicatrizantes, restaurando automaticamente 1 PV por rodada na criatura afetada."}, {"habilidade": "Estabilização Médica", "descricao_habilidade": "Quando atuam em bando sobre um personagem levado a 0 Pontos de Vida (perto da morte), garantem um sucesso automático em testes de Medicina para salvá-lo."}, {"habilidade": "Enzima Antivivo (Ataque a Mortos-Vivos)", "descricao_habilidade": "Habilidade ofensiva ativada exclusivamente contra mortos-vivos (únicas criaturas que despertam o seu ódio). Expelem jatos de enzima concentrada que causam dano  2d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Entes',
    'Planta',
    37,
    4,
    '',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 15, "AGI": 10, "INT": 21, "WILL": 21, "PER": 20, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Esmagamento por Cipós", "descricao_habilidade": "Em combate, a criatura é capaz de esticar e alongar os seus braços lignificados como se fossem cipós flexíveis para golpear alvos distantes. Realiza até dois ataques físicos de esmagamento por turno, infligindo dano baseado em sua Força (30)."}, {"habilidade": "Metamorfose Humanoide", "descricao_habilidade": "Poder místico de assumir a aparência de uma pessoa ou elfo maduro e sábio, frequentemente confundido com um druida. Restrição: Esta forma alternativa não pode ser utilizada durante o dia, período no qual a criatura é biologicamente obrigada a reverter ao seu estado de árvore para realizar fotossíntese."}, {"habilidade": "Comunicação Arbórea", "descricao_habilidade": "Mesmo quando fixa em sua forma vegetal estática, a criatura é capaz de se projetar mentalmente por meio de telepatia para dialogar com qualquer ser presente em sua floresta, além de coordenar pensamentos diretamente com outros entes sem emitir palavras ou gestos."}, {"habilidade": "Reconhecimento Absoluto", "descricao_habilidade": "Aptidão perceptiva que garante que um ente consiga sempre identificar e reconhecer perfeitamente outro membro da sua espécie, independentemente da forma física que ambos estejam utilizando no momento."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Escudeiro',
    'Animal',
    10,
    6,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 0, "AGI": 4, "INT": 2, "WILL": 2, "PER": 4, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Chicoteada de Cauda", "descricao_habilidade": "Ataque físico padrão onde a criatura chicoteia os seus inimigos utilizando a cauda segmentada, causando dano baseado em sua Força (10)."}, {"habilidade": "Simbiose de Combate (Modo Escudo)", "descricao_habilidade": "Quando devidamente treinado, o animal pode obedecer a um comando para se agarrar firmemente ao braço do seu portador. Nesta postura, funciona como um escudo vivo excelente, oferecendo Índice de Proteção 6, bônus defensivo de Armadura 4 e a capacidade de realizar Deflexão para o usuário sob as diretrizes de Parceiro."}, {"habilidade": "Cauda Destacável", "descricao_habilidade": "Enquanto está acoplada no braço do dono em modo escudo, a sua cauda se enrijece e pode ser destacada para servir como uma arma de combate. Causa dano igual à Força do usuário + 1d ou 2d6 + bônus de Força de Vontade. A cauda pode ser recolocada no lugar após o confronto."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Esfinge',
    'Monstro',
    37,
    4,
    '',
    $ATTR${"CON": 18, "FOR": 19, "DEX": 15, "AGI": 15, "INT": 18, "WILL": 18, "PER": 18, "CAR": 14}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Garras", "descricao_habilidade": "Desfere até dois ataques físicos por rodada utilizando as suas garras leoninas afiadas, infligindo 1d10+3 pontos de dano físico a cada impacto bem-sucedido."}, {"habilidade": "Aptidão Mística e Idiomas", "descricao_habilidade": "Profundo intelecto que confere à esfinge o conhecimento de uma vasta gama de idiomas, propriedades de itens mágicos e encantamentos. Quase todas possuem aptidões místicas naturais, dominando feitiços utilitários e variados."}, {"habilidade": "Asas Ocultas", "descricao_habilidade": "Habilidade biológica e mágica exclusiva das fêmeas da espécie, permitindo que façam as suas asas sumirem ou ressurgirem instantaneamente conforme a sua própria vontade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Esqueletos',
    'Morto-Vivo',
    10,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 14, "DEX": 5, "AGI": 5, "INT": 1, "WILL": 1, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Garras", "descricao_habilidade": "Caso esteja desarmado, realiza um ataque físico por turno arranhando o alvo com suas falanges afiadas, infligindo 1d6 pontos de dano."}, {"habilidade": "Ataque por Arma", "descricao_habilidade": "Caso esteja equipado, realiza um ataque por rodada utilizando o armamento fornecido pelo seu invocador (como espadas ou lanças velhas), desferindo dano baseado na arma."}, {"habilidade": "Estrutura Óssea", "descricao_habilidade": "Por não possuir carne, órgãos ou tecidos vulneráveis em sua constituição anatômica, a criatura é naturalmente resistente a perfurações, recebendo sempre metade do dano total proveniente de ataques e armas perfurantes."}, {"habilidade": "Dano Irreversível", "descricao_habilidade": "As energias negativas que o sustentam são instáveis: os esqueletos nunca podem recuperar Pontos de Vida perdidos sob nenhuma circunstância, seja por meio de descanso místico ou magias de cura. Uma vez danificados ou destruídos, seus ossos jamais podem ser restaurados."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Camaleão',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 2, "FOR": 2, "DEX": 0, "AGI": 10, "INT": 1, "WILL": 1, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}, {"habilidade": "Camuflagem Eficiente", "descricao_habilidade": "A criatura possui 90% de chance de camuflagem mimetizada, agindo como se estivesse sob o efeito de invisibilidade em seu ambiente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Corvo',
    'Animal',
    10,
    0,
    '15 M',
    $ATTR${"CON": 5, "FOR": 3, "DEX": 3, "AGI": 5, "INT": 2, "WILL": 2, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}, {"habilidade": "Ataque com Bicada", "descricao_habilidade": "Ataque físico corporal desferido com o bico, causando 1d3 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gato',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 5, "FOR": 3, "DEX": 3, "AGI": 15, "INT": 2, "WILL": 2, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}, {"habilidade": "Ataque com Garras", "descricao_habilidade": "Ataque físico desarmado utilizando as garras, causando 1d3 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cão / Lobo',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 1, "AGI": 10, "INT": 2, "WILL": 2, "PER": 20, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}, {"habilidade": "Ataque com Mordida", "descricao_habilidade": "Ataque físico utilizando as mandíbulas, gerando dano variável baseado no porte do animal entre 1d3 e 1d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Macaco',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 5, "DEX": 7, "AGI": 17, "INT": 3, "WILL": 3, "PER": 15, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}, {"habilidade": "Ataque de Briga", "descricao_habilidade": "Ataque físico ágil desarmado que causa 1d3 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sapo',
    'Animal',
    10,
    0,
    '',
    $ATTR${"CON": 2, "FOR": 2, "DEX": 1, "AGI": 7, "INT": 1, "WILL": 1, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Familiar", "descricao_habilidade": "Quando convive com um usuário de magia, une-se totalmente a ele como um Parceiro, combinando as características mais altas e vantagens. Concede permanentemente +10 PVs ao dono místico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fantasma',
    'Morto-Vivo',
    20,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 15, "WILL": 15, "PER": 22, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Natureza Imaterial", "descricao_habilidade": "Não possui corpo físico. Capaz de voar, levitar e interagir fisicamente com o mundo (como levantar peso ou atacar) projetando sua força de vontade, operando mecanicamente com as capacidades de seu perfil."}, {"habilidade": "Possessão", "descricao_habilidade": "Pode possuir uma criatura humana ou humanoide, assumindo o controle total de seu corpo durante 3d6 rodadas. Nesse período, os atributos do fantasma passam a ser os da vítima possuída."}, {"habilidade": "Aura de Medo Natural", "descricao_habilidade": "Manifesta uma aura mística de pânico em um raio de 50 metros. Qualquer criatura na área deve passar em um teste fácil de Força de Vontade (WILL) ou será forçada a fugir da região imediatamente. Não consome recursos misticos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fênix',
    'Monstro',
    40,
    5,
    '250 M',
    $ATTR${"CON": 35, "FOR": 33, "DEX": 3, "AGI": 15, "INT": 24, "WILL": 24, "PER": 36, "CAR": 20}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Nobreza Guerreira", "descricao_habilidade": "A fênix não obedece a ordens diretas, mas luta voluntariamente pelo que considera justo. Ela sempre recebe a iniciativa em combate de forma automática."}, {"habilidade": "Ataques Naturais", "descricao_habilidade": "Pode desferir um ataque por rodada escolhendo entre uma Bicada (causando 1d6+3 de dano) ou suas Garras (causando 2d6 de dano)."}, {"habilidade": "Sacrifício Heroico", "descricao_habilidade": "Em situações extremas, a criatura explode voluntariamente em uma chuva de fogo que inflige 10d6 de dano em todos os inimigos (poupando aliados) em um raio de até 100m. Desta detonação nascem de 2 a 5 jovens fênix."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fera-Cactus',
    'Planta',
    22,
    3,
    '',
    $ATTR${"CON": 20, "FOR": 18, "DEX": 5, "AGI": 9, "INT": 3, "WILL": 3, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Disparo de Espinhos", "descricao_habilidade": "Pode arremessar de 1 a 6 espinhos longos por turno como um ataque à distância, causando 1d6 de dano por espinho."}, {"habilidade": "Garras Sugadoras de Sangue", "descricao_habilidade": "Ataque físico corporal com garras que causa 1d6+1 de dano. Se o dano final infligido for maior que 1 ponto, os espinhos ocos se cravam na carne e sugam o sangue da vítima, que passa a perder 1d6 PVs por turno automaticamente. Para se libertar, a vítima ou um aliado deve gastar uma ação e obter sucesso em um teste de ataque contra as garras (este ato não fere a fera)."}, {"habilidade": "Passos Almofadados", "descricao_habilidade": "Seus pés são macios e não emitem ruídos ao caminhar, tornando seus movimentos impossíveis de serem detectados audivelmente, exceto por oponentes portando Sentidos Especiais de audição."}, {"habilidade": "Sensibilidade Hidrolítica", "descricao_habilidade": "Água em excesso causa apodrecimento fulminante, matando a criatura em 4 rodadas. Sofre redutor de -1 em testes de resistência contra magias de Água, e sua Armadura é considerada mínima (0) contra ataques desse elemento."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Lagosta da Ruptura',
    'Demônio',
    52,
    5,
    '',
    $ATTR${"CON": 35, "FOR": 32, "DEX": 4, "AGI": 11, "INT": 4, "WILL": 4, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Multiplos Ataques", "descricao_habilidade": "A criatura realiza quatro ataques por turno usando seus quatro braços. Dois ataques são feitos com suas garras pequenas inferiores (1d6 de dano) e dois com suas garras grandes superiores (4d6 de dano com propriedade Vorpal)."}, {"habilidade": "Garras Vorpais", "descricao_habilidade": "Sempre que obtiver um resultado 1 em seu Teste de Habilidade para o ataque com as garras grandes, ou rolar um acerto crítico, o alvo deve fazer imediatamente um Teste de Resistência. Se falhar, tem a cabeça ou um membro decepado."}, {"habilidade": "Proteção Elemental de Carapaça", "descricao_habilidade": "Possui proteção equivalente a 6d6 contra Ácido, Eletricidade ou Veneno mundanos, e 4d6 contra as versões mágicas desses mesmos elementos. Além disso, recebe dano mínimo de qualquer ataque baseado em fogo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fofo',
    'Monstro',
    12,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 5, "AGI": 13, "INT": 4, "WILL": 4, "PER": 13, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Maleabilidade Absoluta", "descricao_habilidade": "Pode moldar seu corpo em formas variadas e úteis (como tendas, travesseiros, para-quedas, sacos de dormir), mas nunca em formas rígidas ou cortantes como lâminas. Pode projetar pseudópodes elásticos para manipular objetos ou atacar a até 10 metros de comprimento."}, {"habilidade": "Ataque de Pseudópode", "descricao_habilidade": "Pode desferir um ataque por rodada com seus tentáculos maleáveis, causando dano igual a sua Força menos 1d6 (mecanicamente anotado no perfil original como 1d3)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fogo-Fátuo',
    'Espírito',
    1,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 0, "AGI": 16, "INT": 3, "WILL": 3, "PER": 16, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Drenagem de Vida", "descricao_habilidade": "O toque do fogo-fátuo ignora completamente o Índice de Proteção (IP) do alvo, infligindo 1 ponto de dano por rodada de contato."}, {"habilidade": "Consumir Alma", "descricao_habilidade": "Quando uma vítima chega a 0 Pontos de Vida, o bando de fogos-fátuos suga sua alma por completo na rodada seguinte. A criatura afetada não pode ser ressuscitada por métodos normais, apenas através de um Desejo. Inofensivo contra construtos, mas afeta mortos-vivos."}, {"habilidade": "Reconstituição", "descricao_habilidade": "Se for destruído, o fogo-fátuo se reforma inteiramente em um período de 3d6+3 dias em uma região próxima ao local do combate."}, {"habilidade": "Vulnerabilidade Física Mundana", "descricao_habilidade": "Embora imune à magia, qualquer ataque físico não-mágico mundano bem-sucedido que cause pelo menos 1 ponto de dano destrói a criatura instantaneamente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Formiga-Hiena',
    'Monstro',
    7,
    1,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 5, "AGI": 10, "INT": 4, "WILL": 4, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Infecciosa", "descricao_habilidade": "Ataque corporal que causa 1d3 de dano. Qualquer criatura ferida deve realizar um Teste de Resistência; se falhar, contrai uma infecção grave que drena 1 PV por dia e impõe um redutor de -1 em todos os seus testes até que seja curada."}, {"habilidade": "Saliva Corruptora", "descricao_habilidade": "Sua saliva é extremamente infecciosa. Qualquer tipo de alimento tocado ou mordido por uma formiga-hiena torna-se imediatamente podre e imprestável para o consumo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Fungi',
    'Planta',
    7,
    0,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 7, "AGI": 7, "INT": 9, "WILL": 9, "PER": 12, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Nuvem de Esporos", "descricao_habilidade": "Em combate, pode exalar uma nuvem de esporos que afeta todas as criaturas em alcance de combate corporal (3 metros de raio). As vítimas devem fazer um Teste de Resistência; em caso de falha, deve-se rolar 2d6 na tabela de efeitos. O efeito dura uma hora ou até ser cancelado misticamente. Construtos são imunes."}, {"habilidade": "Tabela de Efeitos dos Esporos (2d6)", "descricao_habilidade": "2-3: Pânico (igual à magia); 4-5: Desmaio (igual à magia); 6: Paralisia (igual à magia); 7: Insanidade (Loucura de Atas); 8: Gagueira (Gagueira de Raviolius); 9: Cegueira (igual à magia); 10: Sono (igual à magia); 11-12: Petrificação (igual à magia)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gafanhoto-Tigre',
    'Monstro',
    27,
    4,
    '',
    $ATTR${"CON": 17, "FOR": 17, "DEX": 7, "AGI": 15, "INT": 4, "WILL": 4, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Garras", "descricao_habilidade": "Ataque físico corporal desferido com suas garras dianteiras."}, {"habilidade": "Ataque com Mordida", "descricao_habilidade": "Ataque físico corporal potente desferido com suas mandíbulas."}, {"habilidade": "Salto Predatório", "descricao_habilidade": "A criatura é capaz de realizar saltos verticais de até 6 metros de altura e 10 metros de distância para emboscar suas presas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gambá',
    'Animal',
    3,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 3, "AGI": 11, "INT": 2, "WILL": 2, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico."}, {"habilidade": "Jato de Almíscar (Fedor)", "descricao_habilidade": "Quando ameaçado, o gambá ergue a cauda e projeta um jato fétido à distância. O alvo atingido sofre redutor de -1 em Agilidade por uma hora ou até se lavar. A vítima também deve fazer um Teste de Força de Vontade; falhar causa paralisia total por dois turnos (sem ser interrompida por receber danos). Se o alvo possuir Faro Aguçado, não tem direito ao teste de resistência e sofre uma penalidade adicional de -1 em todos os testes enquanto o cheiro persistir."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gárgula',
    'Construto',
    37,
    6,
    '20 M',
    $ATTR${"CON": 27, "FOR": 27, "DEX": 10, "AGI": 20, "INT": 5, "WILL": 5, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corporal duplo realizado com suas garras de pedra."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal realizado com suas mandíbulas de pedra."}, {"habilidade": "Voo", "descricao_habilidade": "A gárgula é capaz de erguer-se no ar e voar livremente."}, {"habilidade": "Conserto de Construto", "descricao_habilidade": "A criatura não recupera Pontos de Vida naturalmente. Ela só pode ser consertada por alguém utilizando ferramentas adequadas e a perícia Máquinas (um teste bem-sucedido restaura 1 PV a cada meia hora de trabalho)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio da Água',
    'Espírito',
    42,
    10,
    '',
    $ATTR${"CON": 37, "FOR": 27, "DEX": 20, "AGI": 25, "INT": 28, "WILL": 28, "PER": 24, "CAR": 18}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Fogo. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Água, Humanos e Espíritos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio da Terra',
    'Espírito',
    52,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 42, "DEX": 20, "AGI": 25, "INT": 28, "WILL": 28, "PER": 24, "CAR": 18}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Ar. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Terra, Fogo e Humanos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio do Ar',
    'Espírito',
    52,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 42, "DEX": 20, "AGI": 25, "INT": 28, "WILL": 28, "PER": 24, "CAR": 18}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Terra. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Ar, Luz, Espíritos e Humanos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio do Fogo',
    'Espírito',
    52,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 37, "DEX": 20, "AGI": 25, "INT": 33, "WILL": 33, "PER": 24, "CAR": 19}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Água. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Fogo, Trevas, Ar e Humanos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio da Luz',
    'Espírito',
    52,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 37, "DEX": 20, "AGI": 25, "INT": 28, "WILL": 30, "PER": 28, "CAR": 21}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Trevas. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Luz, Ar, Espíritos e Humanos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gênio das Trevas',
    'Espírito',
    52,
    10,
    '',
    $ATTR${"CON": 47, "FOR": 37, "DEX": 20, "AGI": 25, "INT": 28, "WILL": 30, "PER": 28, "CAR": 21}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal duplo desferido com os punhos."}, {"habilidade": "Realizar Desejo", "descricao_habilidade": "Uma vez por dia, pode realizar a magia Desejo como uma habilidade natural, sem consumir Pontos de Vida."}, {"habilidade": "Magia Elemental e Rituais", "descricao_habilidade": "Capaz de realizar magias de todos os Caminhos, exceto Luz. Possui dezenas ou centenas de rituais únicos adaptados para seus caminhos favoritos (Trevas, Água, Ar e Humanos). Conhece todas as magias permitidas para seus níveis de Focus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ghoul',
    'Morto-Vivo',
    11,
    0,
    '',
    $ATTR${"CON": 11, "FOR": 12, "DEX": 7, "AGI": 9, "INT": 3, "WILL": 5, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corporal básico realizado com suas garras."}, {"habilidade": "Toque Paralisante", "descricao_habilidade": "O ataque do ghoul carrega uma energia paralisante baseada em sua Força. A vítima atingida fica imobilizada, permitindo que o bando ataque em vantagem."}, {"habilidade": "Lentidão de Combate", "descricao_habilidade": "Devido à sua natureza rígida e cadavérica, a criatura nunca ganha a iniciativa em combate e é incapaz de realizar esquivas."}, {"habilidade": "Dependência de Carne Humana", "descricao_habilidade": "A criatura necessita consumir carne humana periodicamente; a falta desse alimento faz com que ela enfraqueça progressivamente até desaparecer."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gigante Comum',
    'Humanoide',
    27,
    1,
    '',
    $ATTR${"CON": 22, "FOR": 22, "DEX": 7, "AGI": 8, "INT": 10, "WILL": 10, "PER": 10, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Clava", "descricao_habilidade": "Ataque físico corporal desferido com uma clava imensa."}, {"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal básico desferido com os punhos."}, {"habilidade": "Arremesso de Pedra", "descricao_habilidade": "Habilidade natural de arremessar grandes rochas para atingir alvos à distância."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gigante Bicéfalo',
    'Humanoide',
    37,
    2,
    '',
    $ATTR${"CON": 32, "FOR": 32, "DEX": 7, "AGI": 8, "INT": 10, "WILL": 10, "PER": 10, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga Corpórea Dupla", "descricao_habilidade": "Como cada uma de suas cabeças comanda um braço de forma independente, a criatura é capaz de realizar dois ataques físicos baseados em sua Força por turno."}, {"habilidade": "Arremesso de Pedra", "descricao_habilidade": "Habilidade natural de arremessar grandes rochas para atingir alvos à distância."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gigante Real',
    'Humanoide',
    62,
    4,
    '',
    $ATTR${"CON": 43, "FOR": 43, "DEX": 7, "AGI": 8, "INT": 10, "WILL": 6, "PER": 10, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque Massivo com Clava", "descricao_habilidade": "Desfere um golpe devastador usando uma clava proporcional ao seu imenso tamanho."}, {"habilidade": "Arremesso de Pedra Colossal", "descricao_habilidade": "Capaz de arremessar rochas imensas à distância, funcionando de forma similar a um cerco biológico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ciclope',
    'Humanoide',
    37,
    2,
    '',
    $ATTR${"CON": 33, "FOR": 33, "DEX": 7, "AGI": 8, "INT": 16, "WILL": 16, "PER": 10, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Clava", "descricao_habilidade": "Ataque corporal desferido com uma grande clava."}, {"habilidade": "Arremesso de Pedra", "descricao_habilidade": "Habilidade natural de arremessar grandes rochas para atingir alvos à distância."}, {"habilidade": "Olho Mágico", "descricao_habilidade": "O olho único do ciclope concede habilidades visuais sobrenaturais místicas permanentes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gnoll',
    'Humanoide',
    10,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 10, "PER": 10, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Arma", "descricao_habilidade": "Desfere ataques utilizando lanças rústicas, espadas capturadas de inimigos ou clavas de madeira."}, {"habilidade": "Arremesso de Lança", "descricao_habilidade": "Capacidade de utilizar suas lanças rústicas como armas de arremesso à distância."}, {"habilidade": "Código de Honra da Rendição", "descricao_habilidade": "Os gnolls consideram a rendição um ato sagrado e de honra. Eles sempre aceitam a rendição de um inimigo. Da mesma forma, quando percebem que estão em desvantagem ou que o oponente é muito superior, eles se rendem imediatamente esperando clemência ou integração. Atacar um gnoll que se rendeu (ou trair uma rendição) transforma o agressor em um alvo prioritário, fazendo com que ele seja caçado implacavelmente por todas as matilhas da região."}, {"habilidade": "Covardia / Dependência de Número", "descricao_habilidade": "Não possuem muita coragem individual, preferindo evitar combates diretos e equilibrados. Confiam estritamente em emboscadas e na superioridade numérica para garantir a vitória."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Goblin Soldado',
    'Humanoide',
    7,
    0,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 7, "AGI": 10, "INT": 7, "WILL": 7, "PER": 14, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "Enxergam perfeitamente na escuridão total, assim como anões e elfos."}, {"habilidade": "Combate de Infantaria", "descricao_habilidade": "Desfere ataques coordenados utilizando armas simples. Possui bônus de Ataque 25 e Defesa 25."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Goblin Subchefe / Chefe',
    'Humanoide',
    9,
    0,
    '',
    $ATTR${"CON": 9, "FOR": 9, "DEX": 9, "AGI": 10, "INT": 8, "WILL": 8, "PER": 15, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "Enxergam perfeitamente na escuridão total, assim como anões e elfos."}, {"habilidade": "Liderança de Bando", "descricao_habilidade": "Comanda grupos de assalto com táticas selvagens. Possui bônus de Ataque 35 e Defesa 35."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Goblin Cavaleiro',
    'Humanoide',
    13,
    3,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 8, "WILL": 8, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "Enxergam perfeitamente na escuridão total, assim como anões e elfos."}, {"habilidade": "Combate Montado", "descricao_habilidade": "Desfere investidas rápidas em cima de uma montaria loba-das-cavernas. Possui bônus de Ataque 45 e Defesa 20."}, {"habilidade": "Empatia com Lobos", "descricao_habilidade": "Afinidade natural e capacidade de treinar e comandar lobos e feras similares."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Goblin Herói',
    'Humanoide',
    14,
    4,
    '',
    $ATTR${"CON": 14, "FOR": 14, "DEX": 13, "AGI": 10, "INT": 8, "WILL": 8, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "Enxergam perfeitamente na escuridão total, assim como anões e elfos."}, {"habilidade": "Esgrima Veterana", "descricao_habilidade": "Exibe maestria incomum com a espada em combate. Possui bônus de Ataque 45 e Defesa 30."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Grama Carnívora',
    'Planta',
    6,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 12, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Enredar e Imobilizar", "descricao_habilidade": "Ao pisar na grama (andando ou parado), a vítima é agarrada. Exige um teste bem-sucedido de FOR para avançar 1 passo. Falhar no teste derruba a vítima; falhar em 2 testes seguidos imobiliza-a totalmente no chão."}, {"habilidade": "Digestão Enzimática", "descricao_habilidade": "Uma vez que a vítima esteja totalmente amarrada ao chão, a grama secreta uma enzima digestiva que causa 1 ponto de dano por turno até a morte do alvo."}, {"habilidade": "Dano Compartilhado", "descricao_habilidade": "Causar 1d6 de dano a uma seção (1m²) faz a grama soltar a vítima, porém qualquer dano provocado à grama também é aplicado à vítima presa nela. Dano por Eletricidade pode ser usado sem esse risco direto."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hobgoblin Soldado',
    'Humanoide',
    13,
    2,
    '',
    $ATTR${"CON": 11, "FOR": 11, "DEX": 10, "AGI": 10, "INT": 8, "WILL": 8, "PER": 15, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Combate Marcial", "descricao_habilidade": "Treinamento militar rígido. Desfere ataques com bônus de Ataque 35 e Defesa 30."}, {"habilidade": "Conhecimento Técnico", "descricao_habilidade": "Familiaridade básica com engenharia militar e manutenção de máquinas de guerra."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hobgoblin Arqueiro',
    'Humanoide',
    13,
    1,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 11, "AGI": 10, "INT": 8, "WILL": 8, "PER": 15, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Tiro de Cobertura", "descricao_habilidade": "Especialista em disparos precisos à distância. Possui bônus de Ataque 40 e Defesa 0."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hobgoblin Sargento / Capitão',
    'Humanoide',
    18,
    3,
    '',
    $ATTR${"CON": 15, "FOR": 16, "DEX": 10, "AGI": 12, "INT": 10, "WILL": 10, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Comando Tático", "descricao_habilidade": "Liderança militar agressiva que extrai eficiência máxima da tropa. Possui bônus de Ataque 45 e Defesa 40."}, {"habilidade": "Especialização em Máquinas", "descricao_habilidade": "Proficiência avançada na operação, reparo e direcionamento estratégico de catapultas e maquinários de cerco."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hobgoblin Xamã',
    'Humanoide',
    13,
    0,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 13, "WILL": 17, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Defesa Espiritual", "descricao_habilidade": "Utiliza seu cajado e presença mística para combate a curta distância. Possui bônus de Ataque 35 e Defesa 30."}, {"habilidade": "Clericato de Guerra", "descricao_habilidade": "Capacidade de conjurar preces e magias divinas fundamentadas nos caminhos de Água, Espíritos, Terra e Trevas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Bugbear Soldado',
    'Humanoide',
    16,
    1,
    '',
    $ATTR${"CON": 13, "FOR": 17, "DEX": 10, "AGI": 10, "INT": 7, "WILL": 7, "PER": 14, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Passo Silencioso", "descricao_habilidade": "Apesar de seu tamanho e andar desajeitado, conseguem se mover em grande silêncio para desferir ataques de surpresa."}, {"habilidade": "Combate de Vanguarda", "descricao_habilidade": "Desfere golpes devastadores utilizando armas pesadas com bônus de Ataque 45 e Defesa 30."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Bugbear Capitão',
    'Humanoide',
    23,
    3,
    '',
    $ATTR${"CON": 19, "FOR": 18, "DEX": 15, "AGI": 14, "INT": 12, "WILL": 13, "PER": 14, "CAR": 14}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Passo Silencioso", "descricao_habilidade": "Apesar de seu tamanho e andar desajeitado, conseguem se mover em grande silêncio para desferir ataques de surpresa."}, {"habilidade": "Comando Brutal", "descricao_habilidade": "Impõe disciplina nas tropas através de força física intimidadora. Desfere ataques com bônus de Ataque 55 e Defesa 40."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Bugbear Xamã',
    'Humanoide',
    18,
    0,
    '',
    $ATTR${"CON": 14, "FOR": 14, "DEX": 14, "AGI": 10, "INT": 14, "WILL": 16, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Passo Silencioso", "descricao_habilidade": "Apesar de seu tamanho e andar desajeitado, conseguem se mover em grande silêncio para desferir ataques de surpresa."}, {"habilidade": "Combate com Cajado", "descricao_habilidade": "Desfere golpes rústicos focados em canalização. Possui bônus de Ataque 45 e Defesa 30 e causa dano de 1d6 + modificador de força."}, {"habilidade": "Clericato de Feras", "descricao_habilidade": "Capacidade de conjurar magias e preces de suporte baseadas nos caminhos de Água, Espíritos, Terra e Trevas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Galhada',
    'Construto',
    12,
    0,
    '',
    $ATTR${"CON": 12, "FOR": 10, "DEX": 6, "AGI": 8, "INT": 4, "WILL": 4, "PER": 11, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Chifres", "descricao_habilidade": "Ataque físico realizado apenas pelos machos. Teste: 40/0. Dano: 1d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Espada-da-Floresta',
    'Construto',
    20,
    1,
    '',
    $ATTR${"CON": 15, "FOR": 14, "DEX": 8, "AGI": 8, "INT": 8, "WILL": 4, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque corporal básico com suas garras vegetais. Teste: 50/50. Dano: 1d10."}, {"habilidade": "Espada de Espinhos", "descricao_habilidade": "Utiliza uma espada longa de madeira muito dura e coberta de espinhos. Trata-se de uma Arma Especial que perde suas propriedades se afastada da criatura por mais de sete dias. Se perdida ou desarmada, a criatura faz brotar outra de seu antebraço direito em uma semana."}, {"habilidade": "Crescimento Energético", "descricao_habilidade": "Ataques luminosos ou elétricos direcionados a esta criatura fazem com que ela cresça, curando-a e fazendo com que ganhe os Pontos de Vida que deveria perder com o ataque."}, {"habilidade": "Camuflagem Natural", "descricao_habilidade": "A criatura é quase invisível quando está inserida em seu ambiente natural."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Árvore-Matilha',
    'Construto',
    62,
    3,
    '',
    $ATTR${"CON": 30, "FOR": 35, "DEX": 6, "AGI": 10, "INT": 7, "WILL": 4, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordidas Múltiplas", "descricao_habilidade": "A criatura ataca mordendo com suas cabeças. Ela possui exatamente uma cabeça ativa para cada 6 PVs de vida atual. Cada vez que perde 6 PVs, uma de suas cabeças morre. Ataques desferidos diretamente contra o tronco central são mecanicamente inúteis. Teste: 75/0. Dano: 1d10 por mordida."}, {"habilidade": "Uivo Aterrador", "descricao_habilidade": "Pode emitir um uivo assustador uma vez por dia para cada cabeça viva que possuir. Todas as vítimas na área devem ser bem-sucedidas em um Teste de Resistência ou fugirão apavoradas por dez rodadas."}, {"habilidade": "Sentidos Sobrenaturais", "descricao_habilidade": "Apesar de não possuir olhos físicos, a criatura é capaz de enxergar perfeitamente no escuro total e detectar elementos invisíveis."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Golfinho',
    'Animal',
    22,
    2,
    '',
    $ATTR${"CON": 22, "FOR": 22, "DEX": 0, "AGI": 12, "INT": 4, "WILL": 4, "PER": 16, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pancada", "descricao_habilidade": "Ataque físico corporal básico. Teste: 55/0. Dano: 1d6."}, {"habilidade": "Disparo Atordoador (Sonar)", "descricao_habilidade": "Ataque sônico direcionado ao sistema nervoso do alvo que não causa dano físico. A vítima deve realizar um Teste de Resistência -1; se falhar, fica inconsciente ou incapacitada por 10 minutos (reduzido em 1 minuto para cada ponto de Resistência que o alvo possuir)."}, {"habilidade": "Guincho de Alta-Frequência", "descricao_habilidade": "Habilidade defensiva extrema utilizada apenas quando o golfinho está muito assustado ou sob ameaça real de morte. Emite um som agudo devastador capaz de dilacerar a carne do alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gondo',
    'Monstro',
    32,
    2,
    '',
    $ATTR${"CON": 22, "FOR": 22, "DEX": 18, "AGI": 20, "INT": 4, "WILL": 4, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo utilizando suas garras afiadas. Teste: 75/60. Dano: 1d6+5."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico. Teste: 60/0. Dano: 1d6."}, {"habilidade": "Chifres", "descricao_habilidade": "Ataque físico alternativo, geralmente reservado para disputas reprodutivas. Teste: 75/0. Dano: 1d6+3."}, {"habilidade": "Ataque de Carga (Chifres)", "descricao_habilidade": "Ataque de investida com os chifres. Requer pelo menos 10 metros de distância para correr. Causa dano de 2d6+6 (ou dano dobrado se puder correr livremente)."}, {"habilidade": "Invisibilidade na Escuridão", "descricao_habilidade": "A criatura gera uma aura mágica que camufla seu corpo à noite, concedendo 90% de Invisibilidade na escuridão."}, {"habilidade": "Passos Sísmicos", "descricao_habilidade": "Apesar de sua camuflagem mágica e de não produzir ruído sonoro, seus passos provocam leves tremores na terra que podem denunciar sua presença."}, {"habilidade": "Fraqueza Diurna", "descricao_habilidade": "Qualquer ação realizada durante o período diurno, mesmo em locais escuros, sofre um redutor de -1."}, {"habilidade": "Heliofobia", "descricao_habilidade": "Quando exposto diretamente à luz solar, sofre um redutor de -3 em suas ações e tenta fugir imediatamente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Górgon',
    'Monstro',
    55,
    6,
    '',
    $ATTR${"CON": 41, "FOR": 42, "DEX": 3, "AGI": 14, "INT": 0, "WILL": 0, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Chifres", "descricao_habilidade": "Ataque físico de chifrada corporal básica. Teste: 75/0. Dano: 2d6+8 (calculado como Força + 1d6)."}, {"habilidade": "Ataque Especial: Carga", "descricao_habilidade": "Investida violenta na qual a criatura corre em direção ao alvo. Requer pelo menos 10 metros de distância. Aplica o redutor normal de H-1. Teste: 50/0. Dano: 5d6+5 (calculado como Força + 3d6)."}, {"habilidade": "Bafo de Gás Venenoso (Petrificação)", "descricao_habilidade": "Disparo de uma nuvem de gás expelida pela boca e fendas da armadura corporal, cobrindo uma área de 3 metros de raio. Todas as vítimas na área devem ser bem-sucedidas em um Teste de Resistência ou serão transformadas em pedra (efeito idêntico ao da magia Petrificação). Recarga: 1 vez a cada 5 rodadas."}, {"habilidade": "Imunidade a Petrificação", "descricao_habilidade": "O próprio górgon é imune aos efeitos de petrificação causados por seu gás ou por fontes externas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Leão',
    'Animal',
    42,
    1,
    '',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 3, "AGI": 20, "INT": 2, "WILL": 2, "PER": 20, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo. Teste: 75/60. Dano: 1d6+9."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico. Teste: 65/0. Dano: 2d6."}, {"habilidade": "Salto", "descricao_habilidade": "A criatura é capaz de saltar grandes distâncias ativamente."}, {"habilidade": "Sentidos Aguçados", "descricao_habilidade": "Possui sentidos extremamente apurados."}, {"habilidade": "Visão Noturna", "descricao_habilidade": "Capacidade de enxergar no escuro."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Tigre',
    'Animal',
    42,
    1,
    '',
    $ATTR${"CON": 29, "FOR": 29, "DEX": 3, "AGI": 19, "INT": 2, "WILL": 2, "PER": 20, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo. Teste: 70/60. Dano: 1d6+8."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico. Teste: 75/0. Dano: 2d6+1."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Leopardo',
    'Animal',
    20,
    0,
    '',
    $ATTR${"CON": 15, "FOR": 15, "DEX": 3, "AGI": 19, "INT": 2, "WILL": 2, "PER": 20, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo. Teste: 60/60. Dano: 1d6+3."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico. Teste: 55/0. Dano: 2d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Babuíno',
    'Animal',
    18,
    0,
    '',
    $ATTR${"CON": 15, "FOR": 15, "DEX": 9, "AGI": 18, "INT": 3, "WILL": 3, "PER": 20, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corporal com suas garras. Teste: 60/60. Dano: 1d6+3."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Chimpanzé',
    'Animal',
    17,
    0,
    '',
    $ATTR${"CON": 18, "FOR": 17, "DEX": 10, "AGI": 20, "INT": 3, "WILL": 3, "PER": 20, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico corporal desarmado. Teste: 70/60. Dano: 1d6+5."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corporal básico. Teste: 75/0. Dano: 1d3."}, {"habilidade": "Arremessar Esterco", "descricao_habilidade": "Ação executada como manifestação de irritação contra alvos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gorila',
    'Animal',
    22,
    1,
    '',
    $ATTR${"CON": 26, "FOR": 30, "DEX": 10, "AGI": 18, "INT": 3, "WILL": 3, "PER": 15, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga (x2)", "descricao_habilidade": "Ataque físico corporal duplo com golpes desarmados. Teste: 50/50. Dano: 1d6+5."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Orangotango',
    'Animal',
    75,
    6,
    '',
    $ATTR${"CON": 53, "FOR": 52, "DEX": 10, "AGI": 9, "INT": 3, "WILL": 3, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo com seus membros superiores. Teste: 60/50. Dano: 3d6+14."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Gorila Gigante',
    'Monstro',
    75,
    6,
    '',
    $ATTR${"CON": 53, "FOR": 52, "DEX": 10, "AGI": 9, "INT": 3, "WILL": 3, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras (x2)", "descricao_habilidade": "Ataque físico corporal duplo esmagador utilizando seus imensos punhos/garras. Teste: 60/50. Dano: 3d6+14."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Grifo',
    'Animal',
    31,
    1,
    '25 M',
    $ATTR${"CON": 30, "FOR": 33, "DEX": 3, "AGI": 12, "INT": 3, "WILL": 13, "PER": 20, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "A criatura é capaz de voar ativamente a uma velocidade impressionante de 25m/s."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico corporal com as garras (x2). Teste: 60/60. Dano: 1d10+5."}, {"habilidade": "Bicada", "descricao_habilidade": "Ataque físico corporal básico com o bico. Teste: 65/0. Dano: 1d6 (dano calculado como Força + 1d6)."}, {"habilidade": "Obsessão por Carne de Cavalo", "descricao_habilidade": "Cavalos são o prato favorito dos grifos. Evitar que um grifo ataque qualquer cavalo próximo exige que o domador/mestre passe em um Teste de Habilidade com redutor de -3 (H-3)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Guerreiro da Luz',
    'Construto',
    33,
    6,
    '',
    $ATTR${"CON": 27, "FOR": 27, "DEX": 14, "AGI": 14, "INT": 14, "WILL": 14, "PER": 20, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Espada de Vidro Sagrada", "descricao_habilidade": "Ataque corporal com sua espada transparente (x2). Trata-se de uma Arma Especial Sagrada e Vorpal. Teste: 80/60. Dano: 1d10+6. A arma está integrada ao corpo do golem e só pode ser removida com sua destruição total."}, {"habilidade": "Escudo de Vidro (Reflexão)", "descricao_habilidade": "O escudo integrado ao corpo do golem possui a capacidade de refletir ataques à distância, conforme as regras da vantagem Reflexão."}, {"habilidade": "Raio de Luz", "descricao_habilidade": "Pode disparar pela fenda do elmo um feixe luminoso concentrado. Limitação: até três vezes ao dia. Dano: 4d6+6."}, {"habilidade": "Código de Honra", "descricao_habilidade": "Segue o Código de Honra dos Heróis e da Honestidade."}, {"habilidade": "Vulnerabilidade a Trevas", "descricao_habilidade": "A criatura sofre mais dano quando exposta a magias ou ataques baseados em Trevas."}, {"habilidade": "Imunidade a Magias do Caminho da Luz", "descricao_habilidade": "Totalmente invulnerável a feitiços e magias pertencentes ao Caminho da Luz."}, {"habilidade": "Imunidade a Efeitos Luminosos", "descricao_habilidade": "Não pode ser danificado ou cegado por nenhum ataque ou magia baseado em Luz."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Halfling',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Arremesso de Pedras", "descricao_habilidade": "A técnica de combate e esporte favorita da raça, sendo a forma mais eficiente de ataque para halflings aventureiros."}, {"habilidade": "Resistência à Magia", "descricao_habilidade": "Possuem uma resistência natural contra efeitos mágicos."}, {"habilidade": "Atributos Raciais (+1 Agilidade)", "descricao_habilidade": "Recebem bônus de +1 em Agilidade (até o máximo de AGI 5)."}, {"habilidade": "Modelo Especial", "descricao_habilidade": "Devido ao tamanho reduzido, não conseguem utilizar roupas, armaduras ou equipamentos fabricados para humanos."}, {"habilidade": "Fraqueza Física (-2 em Força)", "descricao_habilidade": "Sofrem redutor de -2 em sua Força (até o mínimo 0)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Harpia',
    'Monstro',
    31,
    2,
    '20 M',
    $ATTR${"CON": 27, "FOR": 23, "DEX": 14, "AGI": 14, "INT": 18, "WILL": 18, "PER": 18, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "A criatura é capaz de voar de forma natural."}, {"habilidade": "Canto Mágico Hipnótico", "descricao_habilidade": "A harpia atrai suas vítimas utilizando um canto mágico idêntico à magia Canto da Sereia, sem gastar Pontos de Vida. Se mais de uma harpia cantar em conjunto, as vítimas sofrem redutor de -1 em seu Teste de Resistência para cada harpia extra presente. Caso a vítima resista ao efeito uma vez, torna-se permanentemente imune ao canto deste ou de qualquer outro bando."}, {"habilidade": "Canto de Dominação", "descricao_habilidade": "As harpias podem usar seu canto alternativamente para conjurar a magia Dominação Total contra um único alvo por vez. Exige um Teste Normal de Resistência da vítima, aplicando-se um redutor de -1 para cada harpia extra participando do coro. O efeito dura apenas enquanto o bando mantiver o canto (que pode ser sustentado por até 1d6 horas). Caso a vítima resista uma vez, torna-se permanentemente imune."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Branca',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Gelo", "descricao_habilidade": "Pode exalar um cone de frio e gelo de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano de frio a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Negra',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Veneno", "descricao_habilidade": "Pode exalar um cone de veneno químico de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano químico/venenoso a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Verde',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Ácido", "descricao_habilidade": "Pode exalar um cone de ácido químico corrosivo de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano de ácido a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Azul',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Relâmpago", "descricao_habilidade": "Pode exalar um cone de energia elétrica e relâmpagos de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano elétrico a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Marinha',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Água Fervente", "descricao_habilidade": "Pode exalar um cone de água superaquecida a alta pressão de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano químico/fogo/calor a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hidra Vermelha',
    'Monstro',
    50,
    5,
    '',
    $ATTR${"CON": 43, "FOR": 23, "DEX": 4, "AGI": 11, "INT": 3, "WILL": 13, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Crescimento de Cabeças", "descricao_habilidade": "Sempre que sofrer 5 ou mais pontos de vida em dano por ataques cortantes, uma cabeça é decepada. No turno seguinte, nascem duas cabeças no lugar, aumentando sua Resistência em +1 e somando +5 PV ao total (limite máximo de 10 cabeças)."}, {"habilidade": "Mapeamento de Ataques por Cabeça", "descricao_habilidade": "A criatura possui uma quantidade de ataques de mordida equivalente ao seu número atual de cabeças. Suas cabeças possuem um alcance de ataque de 10 metros."}, {"habilidade": "Sopro de Fogo", "descricao_habilidade": "Pode exalar um cone de chamas intensas de 10 metros de comprimento por 8 metros de largura na base. Causa 6d6+6 de dano de fogo a todos na área. Alvos que passem no teste de esquiva ainda sofrem metade do dano. Pode ser usado 3 vezes ao dia."}, {"habilidade": "Tiro Múltiplo", "descricao_habilidade": "Ao usar seu sopro elemental, pode dividir seu poder de fogo total em disparos individuais de 1d6 por cabeça contra alvos diferentes, ou concentrar o dano total em um único alvo. Não exige teste de acerto contra o primeiro alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Hipogrifo',
    'Monstro',
    66,
    2,
    '',
    $ATTR${"CON": 36, "FOR": 26, "DEX": 18, "AGI": 16, "INT": 16, "WILL": 16, "PER": 20, "CAR": 18}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "O hipogrifo é capaz de voar de forma natural e nunca se cansa durante o voo."}, {"habilidade": "Montaria do deus do Caos", "descricao_habilidade": "Apenas personagens que possuem a desvantagem Insano podem cavalgar o hipogrifo com segurança. Qualquer personagem são que tente cavalgá-lo deve passar em um Teste de Resistência ou se tornará Insano imediatamente."}, {"habilidade": "Imortalidade do Caos", "descricao_habilidade": "Caso o hipogrifo seja destruído, ele sempre ressuscitará após uma semana, recriado pelo deus do Caos."}, {"habilidade": "Ataque Múltiplo", "descricao_habilidade": "O hipogrifo é capaz de desferir ataques rápidos e adicionais combinando suas garras e bico, raramente errando seus alvos."}, {"habilidade": "Forma Humana", "descricao_habilidade": "O hipogrifo pode se transformar em um jovem cigano adornado com joias e roupas coloridas que se diverte propondo enigmas a aventureiros. Ele é capaz de falar em ambas as formas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Escorpião',
    'Monstro',
    23,
    2,
    '',
    $ATTR${"CON": 23, "FOR": 19, "DEX": 4, "AGI": 14, "INT": 12, "WILL": 12, "PER": 18, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pinçadas Aprisionantes", "descricao_habilidade": "Caso a criatura acerte os dois ataques de pinça no mesmo turno contra o mesmo alvo, a vítima fica presa e incapaz de lutar até obter sucesso em um Teste de Força."}, {"habilidade": "Ferrada Certeira", "descricao_habilidade": "O homem-escorpião pode atacar automaticamente com seu ferrão venenoso, sem necessidade de testes, qualquer alvo que esteja atualmente preso por suas pinças."}, {"habilidade": "Ataque Especial com Cauda", "descricao_habilidade": "Realiza um único ataque com a cauda por turno que recebe um bônus de Força (+2 de dano), mas sofre uma penalidade de Habilidade (-1 para acertar)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Escorpião-Gigante',
    'Monstro',
    33,
    3,
    '',
    $ATTR${"CON": 22, "FOR": 22, "DEX": 4, "AGI": 14, "INT": 2, "WILL": 2, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pinçadas Aprisionantes", "descricao_habilidade": "Ao acertar os dois ataques de pinça no mesmo turno contra o mesmo alvo, a vítima fica presa e incapaz de lutar até obter sucesso em um Teste de Força."}, {"habilidade": "Ferrada Certeira", "descricao_habilidade": "Pode atacar automaticamente com seu ferrão venenoso, sem necessidade de testes de acerto, qualquer alvo que esteja atualmente preso por suas pinças."}, {"habilidade": "Veneno de Escorpião", "descricao_habilidade": "Vítimas atingidas pelo ferrão devem fazer um Teste de Resistência com bônus de +1. Se falharem, sofrem um dano extra de 3d6 pontos de vida."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Lagarto',
    'Monstro',
    17,
    1,
    '',
    $ATTR${"CON": 13, "FOR": 14, "DEX": 12, "AGI": 12, "INT": 9, "WILL": 9, "PER": 15, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Morcego',
    'Monstro',
    10,
    0,
    '10 M',
    $ATTR${"CON": 10, "FOR": 11, "DEX": 10, "AGI": 10, "INT": 6, "WILL": 6, "PER": 15, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "O homem-morcego é capaz de voar de forma natural."}, {"habilidade": "Língua Flexível", "descricao_habilidade": "Possui uma língua de 1 metro extremamente maleável que compensa a ausência de mãos funcionais, permitindo a manipulação de objetos e alimentos."}, {"habilidade": "Escalada Furtiva", "descricao_habilidade": "Graças a um grande polegar em formato de garra, a criatura é capaz de escalar árvores e superfícies rochosas com facilidade."}, {"habilidade": "Bombardeio de Guano", "descricao_habilidade": "Para afastar invasores de seu território sem entrar em combate direto, o bando sobrevoa os alvos de grande altitude e deixa cair esterco sobre eles. O ataque é inofensivo, mas pode apagar tochas (evitado com um teste de Habilidade) e bloqueia totalmente o olfato do personagem até que ele se limpe."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Morcego-Vampiro',
    'Monstro',
    21,
    1,
    '10 M',
    $ATTR${"CON": 16, "FOR": 19, "DEX": 10, "AGI": 15, "INT": 10, "WILL": 10, "PER": 25, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "O morcego-vampiro é capaz de voar de forma natural."}, {"habilidade": "Sentidos Aguçados", "descricao_habilidade": "Possui percepção extra-sensorial muito desenvolvida para detectar presas em cavernas completamente escuras."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Serpente',
    'Monstro',
    21,
    1,
    '',
    $ATTR${"CON": 19, "FOR": 21, "DEX": 10, "AGI": 20, "INT": 12, "WILL": 12, "PER": 15, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Máscara Ilusória", "descricao_habilidade": "Capacidade natural de assumir um disfarce mágico ilusório de uma única pessoa humanoide (como um humano, elfo ou anão específico)."}, {"habilidade": "Expelir Enzima Ácida", "descricao_habilidade": "Ataque químico à distancia que causa dano corrosivo equivalente a um disparo básico."}, {"habilidade": "Veneno Paralisante", "descricao_habilidade": "Ataque bucal que expele um veneno paralisante (efeito idêntico à Vantagem Paralisia), exigindo Força de Defesa 40 do alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homúnculo',
    'Construto',
    8,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 9, "DEX": 10, "AGI": 20, "INT": 0, "WILL": 0, "PER": 15, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "O homúnculo é capaz de voar de forma natural e muito veloz."}, {"habilidade": "Picada Venenosa", "descricao_habilidade": "Alguns homúnculos podem injetar um veneno letal em suas vítimas. O alvo deve ter sucesso em um Teste de Resistência ou começará a perder 1 PV por turno até a morte. O veneno pode ser detido com um teste bem-sucedido de Medicina (Habilidade +1) ou com qualquer magia de cura (que, usada desta forma, neutraliza a toxina mas não restaura PV)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Horror dos Túmulos',
    'Monstro',
    25,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 11, "INT": 2, "WILL": 2, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Contágio Dissolvente", "descricao_habilidade": "Ao acertar um ataque ou caso receba um ataque desarmado (mãos vazias), a criatura deposita uma gosma ácida no alvo. Essa substância dissolve vestimentas e armaduras, reduzindo 1 ponto de Armadura a cada 3 turnos. Quando a Armadura é zerada, passa a infligir 1 ponto de dano por turno na carne da vítima. Se o alvo for reduzido a 0 PV por este efeito, sua carne é totalmente consumida até restar apenas a ossada, transformando-se em um novo Horror dos Túmulos. Livrar-se da gosma exige gastar 1 turno inteiro, sendo o fogo ou danos mágicos os únicos meios eficazes de neutralizá-la."}, {"habilidade": "Forma Hospedeira", "descricao_habilidade": "Ataques físicos convencionais conseguem apenas despedaçar o esqueleto que a criatura habita, impedindo-a de lutar temporariamente. O invertebrado em si só pode ser destruído de forma definitiva se for submetido a fogo ou magias."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ictiossauro',
    'Animal',
    45,
    1,
    '10 M',
    $ATTR${"CON": 44, "FOR": 44, "DEX": 0, "AGI": 11, "INT": 2, "WILL": 2, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Sentidos Aguçados: Sentidos equivalentes aos dos selakos.", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Incubador',
    'Monstro',
    25,
    2,
    '',
    $ATTR${"CON": 22, "FOR": 11, "DEX": 0, "AGI": 17, "INT": 3, "WILL": 3, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Paralisia: O incubador tenta paralisar a vítima com o veneno dos ferrões.", "descricao_habilidade": ""}, {"habilidade": "Mordida: Dano 1d6 + Contágio.", "descricao_habilidade": ""}, {"habilidade": "Incubação: Usa um ferrão especial na cauda para inserir uma larva no ventre da vítima. A remoção sem matar o hospedeiro exige a magia Desejo.", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Larva do Incubador',
    'Monstro',
    7,
    1,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 0, "AGI": 11, "INT": 2, "WILL": 2, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Explosão do Peito: Causa 4d6 de dano (sem teste de proteção) ao emergir do hospedeiro.", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Louva-a-deus da Ruptura',
    'Demônio',
    35,
    4,
    '',
    $ATTR${"CON": 20, "FOR": 21, "DEX": 6, "AGI": 16, "INT": 6, "WILL": 6, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo: Capaz de voar.", "descricao_habilidade": ""}, {"habilidade": "Ataque em Mergulho: Recebe bônus de H+1 em ataques durante um mergulho.", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-formiga da Ruptura',
    'Demônio',
    15,
    3,
    '',
    $ATTR${"CON": 13, "FOR": 15, "DEX": 6, "AGI": 13, "INT": 4, "WILL": 4, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Katrak',
    'Animal',
    2,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 0, "AGI": 13, "INT": 1, "WILL": 1, "PER": 14, "CAR": 11}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mimetismo Vocálico: Consegue aprender a pronunciar palavras, frases e canções inteiras.", "descricao_habilidade": ""}, {"habilidade": "Bolsa Ventral: O macho possui uma bolsa elástica capaz de transportar volumes duas vezes maiores que o seu próprio corpo.", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Kill''bone',
    'Animal',
    25,
    2,
    '',
    $ATTR${"CON": 22, "FOR": 15, "DEX": 2, "AGI": 13, "INT": 2, "WILL": 2, "PER": 24, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque Especial: Pode rolar sobre o inimigo para causar dano com seus espinhos (3d6).", "descricao_habilidade": ""}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Kobold Guarda',
    'Humanoide',
    7,
    2,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 7, "AGI": 10, "INT": 7, "WILL": 7, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "A criatura é capaz de enxergar perfeitamente na ausência total de luz."}, {"habilidade": "Ataque: Espada Curta", "descricao_habilidade": "Ataque com espada curta. Teste de acerto: 30/30. Dano: 1d6."}, {"habilidade": "Defesa: Escudo", "descricao_habilidade": "Capacidade de bloqueio defensivo utilizando escudo. Valor: 0/30."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Kobold Xamã',
    'Humanoide',
    11,
    2,
    '',
    $ATTR${"CON": 8, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 7, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Visão no Escuro", "descricao_habilidade": "A criatura é capaz de enxergar perfeitamente na ausência de luz."}, {"habilidade": "Magia e Milagres", "descricao_habilidade": "Possui 3 Pontos de Magia (PM) e 3 Pontos de Fé (PF). Tem acesso aos caminhos mágicos de Água, Ar, Trevas e Animais."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Kraken',
    'Monstro',
    110,
    6,
    '',
    $ATTR${"CON": 77, "FOR": 77, "DEX": 10, "AGI": 10, "INT": 7, "WILL": 7, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Multi-ataque: Tentáculos", "descricao_habilidade": "A criatura possui múltiplos tentáculos que agem como combatentes separados. Cada tentáculo possui 35 PVs e IP 4. O ataque padrão possui teste 60/20 e causa 2d6+12 de dano."}, {"habilidade": "Multi-ataque: Tentáculos Maiores", "descricao_habilidade": "Possui 2 tentáculos maiores (de 10 a 60 metros) que realizam ataques com teste 50/30, causando 4d6+12 de dano."}, {"habilidade": "Constrição e Arrastar", "descricao_habilidade": "A criatura tenta prender a vítima com um ou mais tentáculos para puxá-la em direção à sua boca (bico) submersa."}, {"habilidade": "Fisiologia dos Tentáculos", "descricao_habilidade": "O dano causado aos tentáculos não reduz os PVs principais do Kraken. Cada tentáculo pode ser inutilizado individualmente ao receber dano igual à sua própria resistência e só pode ser cortado por armas de corte."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Senhor das Profundezas',
    'Demônio',
    250,
    15,
    '',
    $ATTR${"CON": 95, "FOR": 100, "DEX": 15, "AGI": 15, "INT": 45, "WILL": 45, "PER": 45, "CAR": 20}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Tentáculos Abissais", "descricao_habilidade": "Seus tentáculos agem individualmente. Cada um possui 65 PVs e IP 8. Realizam ataques com teste 90/90, causando 3d6+16 de dano."}, {"habilidade": "Tentáculos Abissais Maiores", "descricao_habilidade": "Possui 2 tentáculos colossais principais que realizam ataques com teste 60/60, causando 6d6+16 de dano."}, {"habilidade": "Poderes Telepáticos e Psiônicos", "descricao_habilidade": "A criatura dispõe de uma vasta gama de habilidades psíquicas e telepatia de alcance e efeitos colossais."}, {"habilidade": "Alteração da Realidade", "descricao_habilidade": "Seus desejos e pensamentos tendem a se manifestar fisicamente no mundo real de forma quase instantânea."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Leão-da-guerra',
    'Monstro',
    38,
    3,
    '',
    $ATTR${"CON": 31, "FOR": 31, "DEX": 3, "AGI": 18, "INT": 4, "WILL": 24, "PER": 24, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O leão-da-guerra realiza até três ataques por turno: dois ataques de Garra e um de Mordida."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico. Teste de acerto: 85/70. Dano: 2d6+3."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico. Teste de acerto: 75/20. Dano: 3d6+4."}, {"habilidade": "Rugido Mágico", "descricao_habilidade": "Habilidade natural sem custo de energia que funciona de forma idêntica à magia Pânico, com alcance equivalente ao valor de Resistência da criatura."}, {"habilidade": "Fisiologia Sobrenatural", "descricao_habilidade": "Não respira e nunca necessita de água. Seu sistema digestivo quebra átomos e permite que ele se alimente de qualquer material existente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Lesma-Carnívora',
    'Monstro',
    32,
    0,
    '',
    $ATTR${"CON": 35, "FOR": 15, "DEX": 0, "AGI": 5, "INT": 0, "WILL": 0, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aroma Atraente", "descricao_habilidade": "A lagoa de muco da lesma exala um odor que viaja por quilômetros. Vítimas que se aproximarem devem passar em um teste de Força de Vontade para evitar serem atraídas irresistivelmente para dentro do muco."}, {"habilidade": "Lagoa de Muco Viscoso", "descricao_habilidade": "O muco dificulta a movimentação. Qualquer criatura lutando no interior da lagoa sofre um redutor de -1 em sua Habilidade (ou equivalente de combate) para ataques."}, {"habilidade": "Disparo de Rádula (Arpão)", "descricao_habilidade": "Dispara um tentáculo espinhoso com alcance de 5 metros. Teste de acerto: 60/0. Dano: 1d6+1."}, {"habilidade": "Arrastar e Engolir", "descricao_habilidade": "Qualquer vítima que sofrer 2 ou mais pontos de dano pelo arpão (após dedução do IP) fica presa, sofrendo 1 ponto de dano contínuo por turno que ignora armaduras. A vítima é arrastada 1 metro por turno em direção à boca, a menos que vença um teste de Força resistido contra a Força da lesma."}, {"habilidade": "Digestão Ácida", "descricao_habilidade": "Uma vez dentro da boca da lesma, a vítima sofre continuamente o dano por ácido de 1d6+2 por rodada."}, {"habilidade": "Espirro Ácido", "descricao_habilidade": "Sempre que a lesma for atacada por armas cortantes, o ácido de seu corpo pode espirrar no atacante, causando 1d3 pontos de dano."}, {"habilidade": "Fisiologia do Tentáculo", "descricao_habilidade": "O tentáculo (arpão) possui 5 PVs próprios. Se sofrer 5 ou mais pontos de dano por corte, ele é amputado sem que isso reduza os PVs principais da lesma. Caso perca o tentáculo ou metade de seus PVs totais, a criatura foge submergindo no muco."}, {"habilidade": "Resistência a Danos Físicos", "descricao_habilidade": "A criatura recebe apenas metade do dano proveniente de ataques físicos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Licantropos Humanóides',
    'Humanoide',
    12,
    0,
    '10 M',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 10, "PER": 12, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Sentidos Especiais", "descricao_habilidade": "Devido a traços físicos animalescos, costumam possuir visão na penumbra, olfato ou audição aguçados."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Licantropo Bestiais',
    'Monstro / Humanoide',
    15,
    2,
    '13 M',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 10, "AGI": 13, "INT": 10, "WILL": 10, "PER": 12, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Forma Bestial", "descricao_habilidade": "Na forma de fera ganham garras e presas para ataques naturais."}, {"habilidade": "Transformação Involuntária", "descricao_habilidade": "Muda de forma apenas sob condições específicas (como certas fases da lua ou estresse), conforme o gatilho da maldição."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Licantropo Ferais',
    'Monstro',
    15,
    2,
    '13 M',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 10, "AGI": 13, "INT": 6, "WILL": 12, "PER": 14, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Fúria Incontrolável", "descricao_habilidade": "Quando a transformação ocorre, a fera é dominada pela sede de sangue. Não entende linguagens, não reconhece amigos e só retorna à forma humana após cometer um assassinato."}, {"habilidade": "Forma Feral Ferocidade", "descricao_habilidade": "Realiza múltiplos ataques com garras e mordida."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Lich',
    'Morto-Vivo',
    58,
    3,
    '',
    $ATTR${"CON": 28, "FOR": 25, "DEX": 12, "AGI": 15, "INT": 27, "WILL": 27, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques de garras por turno. Teste de acerto: 75/70. Dano: 1d6+5 ou por efeito de Ritual."}, {"habilidade": "Conjurador Lendário", "descricao_habilidade": "Possui 22 Pontos de Magia e 23 Pontos de Focus. Pode conjurar rituais e magias de qualquer caminho, exceto Luz. É capaz de realizar todas as suas magias conhecidas sem consumir seus próprios Pontos de Vida."}, {"habilidade": "Retorno do Amuleto", "descricao_habilidade": "A alma do Lich está selada em um amuleto oculto. Se destruído em combate, o Lich eventualmente retornará à vida, a menos que o amuleto que guarda sua alma também seja completamente destruído."}, {"habilidade": "Proteção Mágica", "descricao_habilidade": "Possui proteção extra de 3D contra qualquer feitiço ou magia direcionada."}, {"habilidade": "Imunidades de Morto-Vivo", "descricao_habilidade": "Possui todas as imunidades naturais inerentes à condição de morto-vivo."}, {"habilidade": "Invulnerabilidade a Armas Comuns", "descricao_habilidade": "Só pode ser ferido ou sofrer dano por meio de magias ou ataques desferidos por armas mágicas de bônus +2 ou superior."}, {"habilidade": "Imunidade Mental e de Estado", "descricao_habilidade": "Totalmente imune a efeitos de Controle de Mortos-Vivos, Esconjuro, Paralisia e magias de Transformação."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Lobo-das-Cavernas',
    'Monstro',
    28,
    1,
    '',
    $ATTR${"CON": 31, "FOR": 30, "DEX": 3, "AGI": 18, "INT": 2, "WILL": 2, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O lobo realiza até três ataques no mesmo turno: duas garras e uma mordida."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico de garras. Teste de acerto: 75/70. Dano: 2d6+3."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de mordida. Teste de acerto: 70/20. Dano: 3d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mago-Fantasma',
    'Morto-Vivo',
    25,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 14, "WILL": 15, "PER": 10, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque: Toque Drenante", "descricao_habilidade": "Ataque físico de toque. Teste de acerto: 65/70. Dano: 1d3 + efeito especial. O mago-fantasma não causa nenhum outro tipo de dano físico."}, {"habilidade": "Efeito Especial: Drenar Focus", "descricao_habilidade": "Ao ser tocada pelo Mago-Fantasma, a vítima deve realizar um Teste de Resistência. Se falhar, perde permanentemente um ponto de Focus."}, {"habilidade": "Efeito Especial: Drenar Item Mágico", "descricao_habilidade": "Qualquer arma ou item mágico tocado pelo fantasma (ou que o toque) perde suas propriedades mágicas para sempre. No caso de grandes artefatos, o poder é restabelecido após uma semana. Para drenar um item portado por um aventureiro, o espectro precisa apenas ter sucesso em um ataque normal."}, {"habilidade": "Absorção de Magia", "descricao_habilidade": "Qualquer forma de magia lançada diretamente contra o mago-fantasma é totalmente absorvida por ele sem causar nenhum efeito."}, {"habilidade": "Ressurgimento Espectral", "descricao_habilidade": "Quando destruído de forma comum, o mago-fantasma eventualmente ressurge no mesmo local onde morreu."}, {"habilidade": "Vulnerabilidade Inversa", "descricao_habilidade": "Só pode ser atingido e sofrer danos por meio de ataques físicos realizados com armas e projéteis não-mágicos."}, {"habilidade": "Destruição Permanente por Cancelamento de Magia", "descricao_habilidade": "A única forma de destruí-lo permanentemente é utilizando a magia Cancelamento de Magia. Esta magia provoca nele 1 ponto de dano para cada nível de Focus do conjurador. Ele só será banido em definitivo se o golpe final que zerar seus PVs for aplicado por meio deste feitiço."}, {"habilidade": "Imunidade Mágica Total", "descricao_habilidade": "Imune a todas as magias ofensivas, defensivas e de efeito (com exceção de Cancelamento de Magia)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mantícora',
    'Monstro',
    43,
    3,
    '20 M',
    $ATTR${"CON": 36, "FOR": 35, "DEX": 4, "AGI": 15, "INT": 12, "WILL": 12, "PER": 21, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "A criatura é capaz de voar ativamente com velocidade de 20 metros por segundo."}, {"habilidade": "Ataques Múltiplos", "descricao_habilidade": "A mantícora pode realizar até três ataques no mesmo turno: duas garras e um ataque de ferrão."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico de garras. Teste de acerto: 65/60. Dano: 2d6 + bônus de Força."}, {"habilidade": "Ferrão Venenoso", "descricao_habilidade": "Ataque com o ferrão da cauda. Teste de acerto: 50/0. Dano físico: 1d6. Exige que a vítima faça um Teste de Resistência; em caso de falha, a vítima sofre 3d6 adicionais de dano por veneno, o qual ignora a Armadura."}, {"habilidade": "Suicídio Pragmático", "descricao_habilidade": "Por possuir traços comportamentais de escorpião, a mantícora nunca se deixa capturar viva. Se for encurralada ou impossibilitada de vencer, ela usará o próprio ferrão para se suicidar."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mantícora Negra',
    'Monstro',
    43,
    3,
    '20 M',
    $ATTR${"CON": 36, "FOR": 35, "DEX": 4, "AGI": 15, "INT": 12, "WILL": 12, "PER": 21, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "A criatura é capaz de voar ativamente com velocidade de 20 metros por segundo."}, {"habilidade": "Ataques Múltiplos", "descricao_habilidade": "Pode realizar até três ataques no mesmo turno: duas garras e um ataque de ferrão."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico de garras. Teste de acerto: 65/60. Dano: 2d6 + bônus de Força."}, {"habilidade": "Ferrão Venenoso", "descricao_habilidade": "Ataque com o ferrão da cauda. Teste de acerto: 50/0. Dano físico: 1d6. Exige que a vítima faça um Teste de Resistência; em caso de falha, a vítima sofre 3d6 adicionais de dano por veneno, o qual ignora a Armadura."}, {"habilidade": "Canto Melodioso e Encantamento", "descricao_habilidade": "A criatura utiliza sua voz melodiosa para encantar inimigos. Qualquer personagem do sexo masculino que escutar sua voz deve realizar um Teste de Resistência ou será forçado a obedecer a quaisquer comandos dados pela mantícora, inclusive ordens que resultem diretamente na própria morte. É exigido um teste individual para cada comando emitido."}, {"habilidade": "Suicídio Pragmático", "descricao_habilidade": "Quando encurralada ou impossibilitada de vencer, a criatura usa o próprio ferrão para se suicidar, impossibilitando sua captura com vida."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Mastim Gigante',
    'Monstro',
    43,
    2,
    '',
    $ATTR${"CON": 33, "FOR": 33, "DEX": 3, "AGI": 10, "INT": 2, "WILL": 6, "PER": 21, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico potente com as mandíbulas. Teste de acerto: 60/20. Dano: 3d6."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Medusa',
    'Monstro',
    18,
    0,
    '',
    $ATTR${"CON": 14, "FOR": 13, "DEX": 14, "AGI": 15, "INT": 14, "WILL": 15, "PER": 15, "CAR": 16}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Serpentes", "descricao_habilidade": "As serpentes da cabeleira podem fazer até 4 ataques por turno contra um ou mais alvos no corpo a corpo. Teste de acerto: 40/20. Dano: 1 ponto de dano físico + veneno (exige Teste de Resistência com bônus de +1; falha resulta em 1d6 de dano extra por veneno, que ignora a Armadura)."}, {"habilidade": "Ataque: Arco-e-flecha", "descricao_habilidade": "Ataque à distância com arco. Teste de acerto: 80/0. Dano: 1d10."}, {"habilidade": "Olhar Petrificante", "descricao_habilidade": "Capacidade de transformar criaturas vivas em pedra através de contato visual. Funciona como a magia Petrificação, mas não consome Pontos de Vida da Medusa. A vítima deve realizar um Teste de Resistência com redutor de -1 para evitar o efeito. Para evitar este ataque, o oponente deve lutar de olhos fechados."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Meduzóide',
    'Monstro',
    16,
    0,
    '',
    $ATTR${"CON": 4, "FOR": 8, "DEX": 11, "AGI": 9, "INT": 14, "WILL": 15, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque: Tentáculos", "descricao_habilidade": "Realiza até 4 ataques por rodada utilizando seus tentáculos. Teste de acerto: 30/20. Dano: 1d3."}, {"habilidade": "Poderes Telepáticos", "descricao_habilidade": "Atrai suas vítimas através de telepatia natural."}, {"habilidade": "Habilidades Mentais", "descricao_habilidade": "Capaz de lançar magias mentais e o efeito de Paralisia como habilidades naturais com Focus variáveis."}, {"habilidade": "Invisibilidade Aquática", "descricao_habilidade": "A criatura possui 90% de chance de invisibilidade quando está submersa em água."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Megadásipo',
    'Monstro',
    31,
    6,
    '',
    $ATTR${"CON": 20, "FOR": 18, "DEX": 11, "AGI": 11, "INT": 4, "WILL": 5, "PER": 11, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque: Garras", "descricao_habilidade": "Realiza dois ataques por rodada utilizando suas potentes garras escavadoras. Teste de acerto: 50/30. Dano: 2d6+6."}, {"habilidade": "Rolamento Defensivo", "descricao_habilidade": "Quando muito ferido, o megadásipo se fecha em sua carapaça dura (mantendo IP/Armadura 6) e tenta escapar rolando. Qualquer criatura em seu caminho de fuga deve se esquivar para não ser atropelada, sofrendo 1d6 de dano caso falhe."}, {"habilidade": "Sentidos não-visuais", "descricao_habilidade": "Praticamente cego, o megadásipo guia-se inteiramente por vibrações, sons e odores. Por este motivo, é imune a magias e efeitos que dependam de visão, escuridão ou ilusões ópticas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro-gigante',
    'Monstro',
    75,
    7,
    '',
    $ATTR${"CON": 60, "FOR": 58, "DEX": 0, "AGI": 9, "INT": 0, "WILL": 0, "PER": 6, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "Pode realizar até dois ataques de garras ou um único ataque de jato de ácido por rodada."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico de garras colossais. Teste de acerto: 60/30. Dano: 4d6+6."}, {"habilidade": "Jato de Ácido", "descricao_habilidade": "Dispara um jato corrosivo devastador contra seus alvos. Dano: 6d6+6. Limitação: Pode ser utilizado no máximo 3 vezes ao dia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro-Megalonte',
    'Monstro',
    75,
    7,
    '',
    $ATTR${"CON": 60, "FOR": 58, "DEX": 0, "AGI": 9, "INT": 0, "WILL": 0, "PER": 6, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "Pode realizar até dois ataques de garras ou um único ataque de jato de ácido por rodada."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico de garras colossais. Teste de acerto: 60/30. Dano: 4d6+6."}, {"habilidade": "Jato de Ácido", "descricao_habilidade": "Dispara um jato corrosivo devastador contra seus alvos. Dano: 6d6+6. Limitação: Pode ser utilizado no máximo 3 vezes ao dia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sapo-Gigante Titânico',
    'Monstro',
    75,
    5,
    '250 M',
    $ATTR${"CON": 60, "FOR": 58, "DEX": 0, "AGI": 9, "INT": 3, "WILL": 3, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida e Digestão Ácida", "descricao_habilidade": "Ataque físico de mordida. Teste de acerto: 60/0. Dano inicial: 2d6+3. Adicionalmente, as presas presas em sua bocarra sofrem 2d6 de dano por ácido de seu suco gástrico a cada rodada subsequente."}, {"habilidade": "Captura com a Língua", "descricao_habilidade": "Projeta sua língua massiva para capturar criaturas a uma distância de até 100 metros."}, {"habilidade": "Super Salto", "descricao_habilidade": "Capacidade de locomoção ativa que permite saltar distâncias de até 250 metros de uma única vez."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Meio-Dragão',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Herança Dracônica", "descricao_habilidade": "O meio-dragão possui capacidades físicas e mentais muito acima da média, recebendo um bônus de +1 em todas as suas Características (atributos) até um máximo de 5."}, {"habilidade": "Invulnerabilidade Dracônica", "descricao_habilidade": "O meio-dragão herda imunidade total a um tipo específico de energia ou elemento ligado à linhagem de seu pai dragão, devendo escolher apenas uma entre as seguintes opções: Calor/Fogo, Frio/Gelo, Luz, Eletricidade, Som/Vento, Trevas ou Químico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Minotauro',
    'Humanoide',
    20,
    0,
    '',
    $ATTR${"CON": 20, "FOR": 20, "DEX": 13, "AGI": 14, "INT": 12, "WILL": 13, "PER": 12, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque por Arma", "descricao_habilidade": "O minotauro realiza ataques utilizando armas convencionais de combate. O teste de acerto e o dano dependem inteiramente do tipo de arma equipada."}, {"habilidade": "Orientação Labiríntica", "descricao_habilidade": "Minotauros possuem a capacidade natural de memorizar perfeitamente qualquer trajeto realizado no interior de túneis, masmorras, corredores ou catacumbas, sendo totalmente incapazes de se perder nestes ambientes. Esta habilidade não funciona em florestas ou pântanos."}, {"habilidade": "Acrofobia", "descricao_habilidade": "Minotauros possuem um medo instintivo de altura. Estar exposto a qualquer altura superior a 3 metros exige um Teste de Resistência com bônus de +2; caso falhe, o minotauro sofre o efeito idêntico ao da magia Pânico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Monstro da Ferrugem',
    'Monstro',
    6,
    0,
    '',
    $ATTR${"CON": 4, "FOR": 4, "DEX": 4, "AGI": 9, "INT": 1, "WILL": 2, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Toque de Ferrugem", "descricao_habilidade": "O monstro pode realizar dois ataques de antenas por rodada. Esses golpes não causam dano a seres vivos, mas oxidam instantaneamente qualquer metal. Um acerto bem-sucedido reduz 1 ponto de Força (-10% para armas ou escudos) ou -1 IP em Armaduras metálicas."}, {"habilidade": "Degradação de Itens Mágicos", "descricao_habilidade": "Peças mágicas ou Armas Especiais atacadas pelo monstro têm 1 chance em 1d6 de resistir. Em caso de falha, perdem permanentemente suas propriedades místicas e tornam-se itens comuns. Um segundo ataque destrói o item por completo (não se aplica a artefatos e itens de poder equivalente)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Moréia',
    'Animal',
    8,
    0,
    '',
    $ATTR${"CON": 8, "FOR": 4, "DEX": 0, "AGI": 11, "INT": 1, "WILL": 2, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Presa e Veneno", "descricao_habilidade": "Ataque de mordida (teste 50/0, dano 1d6). Ao morder, a criatura trava suas mandíbulas, fazendo com que o veneno escorra para a ferida, causando 2 pontos de dano adicionais por turno (ignora Armadura/IP) até que se solte. Para arrancar a moréia, é necessário passar em um Teste de Força + 1."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Moréia-Titã',
    'Animal',
    8,
    0,
    '',
    $ATTR${"CON": 18, "FOR": 14, "DEX": 0, "AGI": 11, "INT": 1, "WILL": 2, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Presa e Veneno Potente", "descricao_habilidade": "Ataque de mordida (teste 50/0, dano 2d6). Ao morder, a criatura trava suas mandíbulas, aplicando um veneno que causa 4 pontos de dano adicionais por turno (ignora Armadura/IP) até que se solte. Para desvencilhar a criatura, é necessário passar em um Teste de Força + 1."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Múmia',
    'Morto-Vivo',
    33,
    0,
    '',
    $ATTR${"CON": 23, "FOR": 24, "DEX": 11, "AGI": 8, "INT": 12, "WILL": 18, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras Pestilentas", "descricao_habilidade": "Realiza até 2 ataques de garras por turno (dano 1d6 + bônus de Força). Acertos exigem um Teste de Resistência da vítima; em caso de falha, contrai uma doença sobrenatural (maldição) que impõe um redutor de -1 em todos os testes (-3 em Atributos Físicos). Afeta apenas seres vivos."}, {"habilidade": "Aura de Medo", "descricao_habilidade": "Algumas múmias podem exalar uma aura mística que conjura a magia Pânico (alcance igual à sua Resistência) como habilidade natural, sem custo de pontos."}, {"habilidade": "Disfarce Ilusório", "descricao_habilidade": "Pode assumir uma ilusão para se passar por um ser humano comum. O disfarce é dissipado imediatamente se a múmia sofrer dano ou entrar em combate."}, {"habilidade": "Prisão à Tumba", "descricao_habilidade": "A múmia é vinculada à sua tumba por sua maldição. Ao se afastar mais de 100m (ou mais, dependendo de sua idade), começa a se deteriorar e perde 1 PV por turno a cada nascer do sol até retornar ou ser destruída."}, {"habilidade": "Vulnerabilidade ao Fogo", "descricao_habilidade": "Sofre dano normal por fogo, contornando suas imunidades."}, {"habilidade": "Imunidades de Morto-Vivo", "descricao_habilidade": "Possui as imunidades padrões aplicadas a criaturas mortas-vivas."}, {"habilidade": "Invulnerabilidade Seletiva", "descricao_habilidade": "Imune a todas as formas de dano físico comum, podendo ser ferida apenas por fogo, magia e armas mágicas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Naga',
    'Monstro',
    26,
    1,
    '',
    $ATTR${"CON": 19, "FOR": 17, "DEX": 14, "AGI": 13, "INT": 10, "WILL": 15, "PER": 15, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Garras", "descricao_habilidade": "Pode realizar até 2 ataques de garras por turno, causando 1d6 + bônus de Força em caso de acerto."}, {"habilidade": "Ataque Constritor", "descricao_habilidade": "Realiza um ataque inicial de constrição. Se for bem-sucedida, prende a vítima e passa a esmagá-la automaticamente, causando 1d6 + 3 de dano por rodada (ignora Armadura/IP). Uma vítima presa só pode atacar se passar em um Teste de Força, limitada ao uso de armas pequenas (dano máximo 1d6). Ataques de aliados contra a Naga que a prendeu exigem um Teste de Habilidade - 1; em caso de falha, causam metade do dano à própria vítima presa."}, {"habilidade": "Máscara Ilusória", "descricao_habilidade": "Pode assumir a aparência de uma mulher humana. Mantém suas características físicas padrão, mas perde a capacidade de realizar ataques constritores enquanto estiver sob este disfarce."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Neblina-Fantasma',
    'Espírito',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Toque de Energia", "descricao_habilidade": "Pode realizar 2 ataques de toque por turno. Os ataques ignoram Armadura/IP e causam 1d6 pontos de dano espiritual."}, {"habilidade": "Devorar Alma", "descricao_habilidade": "Se a neblina reduzir uma vítima viva (ou morta-viva) a 0 PV, ela consome inteiramente sua alma na rodada seguinte. A vítima não poderá ser ressuscitada por métodos convencionais, exigindo a conjuração de um Desejo. Construtos são imunes a este efeito."}, {"habilidade": "Vulnerabilidade ao Combate Comum", "descricao_habilidade": "Incomumente, sofre danos apenas de armas e ataques completamente mundanos e não mágicos."}, {"habilidade": "Imunidade a Magia e Armas Mágicas", "descricao_habilidade": "É totalmente imune a qualquer tipo de feitiço, magia ou arma mágica (incluindo Armas Especiais)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Neblina-Vampírica',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 14, "WILL": 0, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Corrosão", "descricao_habilidade": "Ataque corrosivo (teste 90/0) que causa 1d6 pontos de dano por rodada a quem estiver envolvido pelas brumas, dissolvendo a vítima e todos os seus pertences. Alvos no interior da névoa podem realizar um Teste de Resistência por rodada para reduzir esse dano pela metade."}, {"habilidade": "Movimento Autônomo", "descricao_habilidade": "A criatura é capaz de se deslocar ativamente na velocidade de uma pessoa caminhando, ignorando a direção das brisas naturais para perseguir e envolver seus alvos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão-Esqueleto',
    'Morto-Vivo',
    42,
    7,
    '',
    $ATTR${"CON": 40, "FOR": 44, "DEX": 10, "AGI": 17, "INT": 0, "WILL": 0, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão realiza até três ataques por turno: duas garras (teste 75/70, dano 2d10+6) e uma mordida (teste 75/0, dano 2d6+3)."}, {"habilidade": "Bafo de Gelo", "descricao_habilidade": "Arma de sopro utilizável de 2 a 5 vezes ao dia, que projeta um jato de ar congelante causando 6d6+6 pontos de dano por frio."}, {"habilidade": "Sentidos Especiais", "descricao_habilidade": "Conserva os sentidos especiais que possuía quando vivo."}, {"habilidade": "Arena", "descricao_habilidade": "Conserva a habilidade Arena que possuía quando vivo."}, {"habilidade": "Dano Permanente", "descricao_habilidade": "Não pode recuperar Pontos de Vida de forma comum. Uma vez danificado, seus ferimentos são permanentes, a menos que sejam utilizadas magias específicas de restauração de mortos-vivos."}, {"habilidade": "Inabilidade de Voo", "descricao_habilidade": "Incapaz de voar devido à ausência de couro em suas asas."}, {"habilidade": "Resistência a Frio", "descricao_habilidade": "Possui resistência de 3d6 contra magias baseadas em frio."}, {"habilidade": "Armadura Extra", "descricao_habilidade": "Recebe apenas metade do dano de ataques causados por armas de corte e perfuração (como lanças, flechas e outros objetos semelhantes)."}, {"habilidade": "Inabilidade de Cura", "descricao_habilidade": "Não pode ser curado com magias, poções ou itens mágicos de cura tradicionais (que causam dano em vez de curar)."}, {"habilidade": "Imunidades de Morto-Vivo", "descricao_habilidade": "Imune a venenos, doenças, magias ou poderes que afetam a mente, e a quaisquer efeitos que funcionem exclusivamente contra criaturas vivas."}, {"habilidade": "Imunidade Absoluta a Frio", "descricao_habilidade": "Não pode ser afetado por ataques baseados em frio ou gelo, sejam eles naturais ou mágicos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão-Zumbi',
    'Morto-Vivo',
    52,
    8,
    '',
    $ATTR${"CON": 40, "FOR": 44, "DEX": 10, "AGI": 17, "INT": 2, "WILL": 0, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão realiza até três ataques por turno: duas garras (teste 70/70, dano 2d10+8) e uma mordida (teste 80/0, dano 2d6+3)."}, {"habilidade": "Bafo de Gelo", "descricao_habilidade": "Arma de sopro utilizável de 2 a 5 vezes ao dia, que projeta um jato de ar congelante causando 7d6+6 pontos de dano por frio."}, {"habilidade": "Voo", "descricao_habilidade": "Apesar de rasgadas, suas asas ainda funcionam, permitindo que a criatura voe."}, {"habilidade": "Sentidos Especiais", "descricao_habilidade": "Conserva os sentidos especiais que possuía quando vivo."}, {"habilidade": "Arena", "descricao_habilidade": "Conserva a habilidade Arena que possuía quando vivo."}, {"habilidade": "Resistência a Frio", "descricao_habilidade": "Possui resistência de 3d6 contra magias baseadas em frio."}, {"habilidade": "Resistência Física", "descricao_habilidade": "Recebe apenas metade do dano de ataques causados por lanças, flechas e outros objetos perfurantes."}, {"habilidade": "Inabilidade de Cura", "descricao_habilidade": "Não pode ser curado com magias, poções ou itens mágicos de cura tradicionais (que causam dano em vez de curar)."}, {"habilidade": "Imunidades de Morto-Vivo", "descricao_habilidade": "Imune a venenos, doenças, magias ou poderes que afetam a mente, e a quaisquer efeitos que funcionem exclusivamente contra criaturas vivas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Dragão-Lich',
    'Morto-Vivo',
    55,
    8,
    '',
    $ATTR${"CON": 49, "FOR": 52, "DEX": 15, "AGI": 17, "INT": 31, "WILL": 31, "PER": 31, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "O dragão realiza até três ataques por turno: duas garras (teste 90/75, dano 2d10+11) e uma mordida (teste 90/0, dano 2d6+6)."}, {"habilidade": "Bafo de Gelo", "descricao_habilidade": "Arma de sopro utilizável de 3 a 8 vezes ao dia, que projeta um jato de ar congelante causando 8d6+8 pontos de dano por frio."}, {"habilidade": "Voo Mágico", "descricao_habilidade": "Suas asas, mesmo sem couro, levitam o dragão magicamente, permitindo que voe."}, {"habilidade": "Poder Mágico Supremo", "descricao_habilidade": "Possui Focus 11-13 em Trevas e 9-11 em todos os outros Caminhos. É capaz de realizar duas magias por rodada sem consumir Pontos de Vida ou Pontos de Magia."}, {"habilidade": "Resistência Mecânica a Perfuração", "descricao_habilidade": "Recebe apenas metade do dano de ataques causados por lanças, flechas e outros objetos perfurantes."}, {"habilidade": "Resistência Mágica Geral", "descricao_habilidade": "Possui resistência de 4d6 contra magias em geral."}, {"habilidade": "Inabilidade de Cura", "descricao_habilidade": "Não pode ser curado com magias, poções ou itens mágicos de cura tradicionais (que causam dano em vez de curar)."}, {"habilidade": "Imunidades de Morto-Vivo", "descricao_habilidade": "Imune a venenos, doenças, magias ou poderes que afetam a mente, e a quaisquer efeitos que funcionem exclusivamente contra criaturas vivas."}, {"habilidade": "Invulnerabilidade a Armas Mundanas", "descricao_habilidade": "Totalmente invulnerável a ataques de armas que não sejam mágicas."}, {"habilidade": "Imunidades de Lich", "descricao_habilidade": "Totalmente imune a Esconjuro de Mortos-Vivos, Paralisia e Transformação."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Nereida Abissal',
    'Monstro',
    25,
    4,
    '',
    $ATTR${"CON": 14, "FOR": 10, "DEX": 12, "AGI": 17, "INT": 14, "WILL": 14, "PER": 14, "CAR": 17}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico básico corpo a corpo realizado com as barbatanas das mãos (teste 50/25), causando 1d6 de dano em caso de acerto."}, {"habilidade": "Controle de Água", "descricao_habilidade": "Capacidade mágica ativa de controlar porções de água em um alcance de até 10 metros."}, {"habilidade": "Invocação da Serpente de Água", "descricao_habilidade": "Invoca uma serpente constituída inteiramente de água capaz de envolver e afogar um oponente. A serpente ressurgirá 2 turnos após ser eliminada e só pode ser destruída por magia com Focus 2 ou superior em Água."}, {"habilidade": "Sensibilidade Vibratória", "descricao_habilidade": "Sendo cega, percebe perfeitamente o ambiente à sua volta por meio de ondulações e vibrações na água."}, {"habilidade": "Invisibilidade Aquática", "descricao_habilidade": "A criatura é quase completamente invisível enquanto estiver submersa em água."}, {"habilidade": "Cegueira", "descricao_habilidade": "A criatura é cega para a visão comum, dependendo de sua sensibilidade vibratória na água."}, {"habilidade": "Resistência a Cortes e Perfurações", "descricao_habilidade": "Sofre apenas metade do dano oriundo de ataques por corte e perfuração."}, {"habilidade": "Vulnerabilidade Seletiva", "descricao_habilidade": "Só pode ser ferida de forma efetiva por magia ou armas mágicas."}, {"habilidade": "Imunidade a Contusão", "descricao_habilidade": "Seu corpo adaptado às pressões abissais é completamente imune a qualquer tipo de dano por contusão."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ninfa',
    'Espírito',
    15,
    0,
    '',
    $ATTR${"CON": 12, "FOR": 9, "DEX": 12, "AGI": 16, "INT": 14, "WILL": 14, "PER": 14, "CAR": 22}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Invisibilidade e Teleporte de Fuga", "descricao_habilidade": "Poderes ativados instantaneamente apenas para fins de evasão quando a criatura se sente ameaçada ou encurralada."}, {"habilidade": "Beijo Purificador", "descricao_habilidade": "O beijo da ninfa acorda alvos inconscientes sob efeito de Coma, cura a maior parte das maldições e cancela determinadas magias de Transformação."}, {"habilidade": "Beleza Absoluta (Voz e Presença)", "descricao_habilidade": "É impossível para qualquer animal selvagem ou humanoide masculino atacá-la após vê-la ou ouvir sua voz melodiosa. Personagens femininos que tentem agredi-la de qualquer forma devem passar em um Teste de Força de Vontade a cada tentativa de ataque."}, {"habilidade": "Atordoamento de Nudez", "descricao_habilidade": "A visão de uma ninfa despida exige de humanoides masculinos um Teste de Força de Vontade. Uma falha drena os Pontos de Vida do alvo para 0, deixando-o inconsciente e em estado de congelamento (idêntico à magia Coma). A vítima acorda apenas com a magia Desejo ou com o beijo da ninfa."}, {"habilidade": "Totalmente Pacífica", "descricao_habilidade": "Incapaz de lutar, usar armas ou realizar ataques de qualquer tipo, mesmo para defender a própria vida; prefere aceitar a morte se não puder fugir."}, {"habilidade": "Vínculo Ambiental", "descricao_habilidade": "Não sobrevive longe de locais de grande beleza natural. Se for removida de seu ecossistema, começará a definhar, morrendo inevitavelmente após 1 hora."}, {"habilidade": "Aversão a Armas e Feiura", "descricao_habilidade": "Recusa-se a conversar com qualquer um vestindo armaduras ou portando armas, e foge imediatamente diante de personagens monstruosos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Observador',
    'Monstro',
    22,
    4,
    '',
    $ATTR${"CON": 15, "FOR": 5, "DEX": 0, "AGI": 15, "INT": 15, "WILL": 12, "PER": 17, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida de Mandíbula", "descricao_habilidade": "Ataque físico corpo a corpo realizado com sua terrível bocarra (teste 60/0), causando 3d6 de dano."}, {"habilidade": "Raio Central de Anti-Magia", "descricao_habilidade": "O grande olho central projeta constantemente um raio de anti-magia (com 3d6 de Força) que atinge toda a área à sua frente, anulando qualquer feitiço lançado contra o Observador ou itens mágicos ativos na área."}, {"habilidade": "Raios dos Olhos Menores", "descricao_habilidade": "A criatura possui em média 9 olhos menores (variando de 4 a 14). Cada um destes olhos possui 5 pontos de Focus em um Caminho de Magia específico e pode realizar um Ritual predeterminado pelo mestre."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ogro Soldado',
    'Humanoide',
    22,
    2,
    '',
    $ATTR${"CON": 20, "FOR": 17, "DEX": 12, "AGI": 11, "INT": 6, "WILL": 6, "PER": 10, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Espada Longa", "descricao_habilidade": "Ataque corpo a corpo realizado com uma espada longa (teste 40/30), causando 1d10+2 de dano."}, {"habilidade": "Má Fama", "descricao_habilidade": "Ogres são sempre temidos e tratados com extrema desconfiança em toda terra dos minotauros."}, {"habilidade": "Inculto", "descricao_habilidade": "Criaturas primitivas que não possuem conhecimentos sofisticados de agricultura, artesanato ou escrita."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ogro Capitão',
    'Humanoide',
    35,
    4,
    '',
    $ATTR${"CON": 21, "FOR": 20, "DEX": 12, "AGI": 11, "INT": 11, "WILL": 6, "PER": 10, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Espada Longa", "descricao_habilidade": "Ataque corpo a corpo realizado com uma espada longa (teste 55/50), causando 1d10+5 de dano."}, {"habilidade": "Má Fama", "descricao_habilidade": "Ogres são sempre temidos e tratados com extrema desconfiança em toda terra dos minotauros."}, {"habilidade": "Inculto", "descricao_habilidade": "Apesar de ser mais inteligente que seus subordinados, o capitão ainda carece de educação formal ou conhecimentos artesanais complexos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Orc',
    'Humanoide',
    9,
    2,
    '',
    $ATTR${"CON": 11, "FOR": 13, "DEX": 10, "AGI": 11, "INT": 6, "WILL": 6, "PER": 10, "CAR": 6}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Espada Longa", "descricao_habilidade": "Ataque corporal com espada longa (teste 40/30) que causa 1d6 pontos de dano."}, {"habilidade": "Infravisão", "descricao_habilidade": "Capacidade de enxergar perfeitamente no escuro devido aos seus hábitos subterrâneos."}, {"habilidade": "Talento de Ofício", "descricao_habilidade": "Excelentes talentos naturais como mineradores e ferreiros."}, {"habilidade": "Analfabetismo", "descricao_habilidade": "Embora possuam linguagem própria falada, os orcs não conhecem a escrita."}, {"habilidade": "Covardia por Intimidação", "descricao_habilidade": "Costumam temer qualquer criatura maior e mais forte que eles, sendo motivados a lutar principalmente através da intimidação de seus líderes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pantera-do-Vidro',
    'Animal',
    35,
    4,
    '',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 3, "AGI": 20, "INT": 3, "WILL": 6, "PER": 21, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "A pantera pode realizar até três ataques por turno: duas garras (teste 70/60, dano 2d6+2) e uma mordida (teste 75/0, dano 2d6+6)."}, {"habilidade": "Garras e Presas Perfurantes", "descricao_habilidade": "Devido à absorção de minerais metálicos das rochas, seus ataques ignoram a jogada normal de armadura do alvo, que recebe automaticamente o resultado mínimo em sua jogada de Armadura (como se tivesse Vulnerabilidade). Esta propriedade é ignorada apenas se o alvo possuir Armadura Extra contra corte."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pássaro Arco-Íris',
    'Animal',
    1,
    0,
    '',
    $ATTR${"CON": 2, "FOR": 2, "DEX": 3, "AGI": 13, "INT": 2, "WILL": 2, "PER": 18, "CAR": 15}$ATTR$::jsonb,
    $ABIL$[]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pégaso',
    'Espírito',
    66,
    2,
    '',
    $ATTR${"CON": 36, "FOR": 26, "DEX": 18, "AGI": 16, "INT": 16, "WILL": 16, "PER": 20, "CAR": 18}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques de Cascos", "descricao_habilidade": "O Pégaso pode desferir dois ataques por rodada usando seus cascos (teste 95/90), causando 2d6+5 pontos de dano."}, {"habilidade": "Ataque de Mordida", "descricao_habilidade": "Ataque corporal secundário com sua mordida (teste 90/20), causando 1d10 pontos de dano."}, {"habilidade": "Coice", "descricao_habilidade": "Ataque violento com as patas traseiras (teste 80/0), causando 3d6 pontos de dano."}, {"habilidade": "Ataque Múltiplo", "descricao_habilidade": "Permite realizar ataques adicionais com alta precisão devido à sua excelente agilidade combativa."}, {"habilidade": "Voo Infatigável", "descricao_habilidade": "Capacidade ativa de voar a velocidades superiores às de um grifo, conseguindo manter o voo em velocidade máxima sem jamais sofrer cansaço."}, {"habilidade": "Transformação Humana", "descricao_habilidade": "Pode se transformar em um elegante guerreiro humano vestindo uma armadura prateada, mantendo a capacidade de falar em ambas as formas."}, {"habilidade": "Ressurreição Divina", "descricao_habilidade": "Caso seja destruído, o Pégaso será recriado pelo poder de seu deus, ressuscitando perfeitamente após 1d6 dias."}, {"habilidade": "Inimigo Mortal", "descricao_habilidade": "Possui rivalidade extrema e ódio pelo Hipogrifo, a montaria do deus do Caos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Peixe-Couraça',
    'Animal',
    33,
    2,
    '',
    $ATTR${"CON": 30, "FOR": 23, "DEX": 0, "AGI": 12, "INT": 2, "WILL": 1, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Pancada de Cabeça", "descricao_habilidade": "Ataque físico de impacto utilizando sua cabeça blindada (teste 60/0), causando 2d6+3 pontos de dano."}, {"habilidade": "Cabeça Blindada", "descricao_habilidade": "Sua cabeça possui placas que concedem IP 4 contra ataques direcionados à sua parte frontal."}, {"habilidade": "Corpo Desprotegido", "descricao_habilidade": "As demais partes do corpo da criatura não possuem armadura (IP 0)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Peixe-Gancho',
    'Animal',
    86,
    2,
    '',
    $ATTR${"CON": 33, "FOR": 23, "DEX": 0, "AGI": 8, "INT": 1, "WILL": 1, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Arpão da Nadadeira", "descricao_habilidade": "Ataque com o primeiro raio articulado de sua nadadeira dorsal (teste 75/0), causando 1d3 de dano. Se causar dano, a vítima deve vencer uma disputa de Força contra o peixe para não ser arrastada e submersa."}, {"habilidade": "Abocanhar Presa", "descricao_habilidade": "Uma vez que o alvo está preso no gancho de sua nadadeira, o peixe realiza ataques automáticos de mordida (teste 30/20 ou automático se submerso), causando 1d3+1 de dano por rodada com bônus de Força."}, {"habilidade": "Sensibilidade à Luz", "descricao_habilidade": "O peixe é extremamente sensível à luz solar direta, evitando a superfície durante o dia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Peixe-Recife',
    'Monstro',
    200,
    12,
    '',
    $ATTR${"CON": 110, "FOR": 110, "DEX": 0, "AGI": 5, "INT": 1, "WILL": 1, "PER": 12, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Planador',
    'Humanoide',
    23,
    1,
    '5 M',
    $ATTR${"CON": 14, "FOR": 14, "DEX": 15, "AGI": 14, "INT": 8, "WILL": 8, "PER": 16, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo utilizando as garras de seus membros. Causa 1d6+1 de dano."}, {"habilidade": "Planar", "descricao_habilidade": "As asas membranosas da criatura permitem amortecer quedas e planar no ar com deslocamento de 5 m/s. Exige que a criatura ganhe altura escalando previamente."}, {"habilidade": "Escalada Ágil", "descricao_habilidade": "O planador consegue escalar superfícies verticais, especialmente árvores, com extrema agilidade e velocidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Sapo Guerreiro',
    'Humanoide',
    9,
    2,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 10, "INT": 7, "WILL": 7, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Espreitar nas Árvores", "descricao_habilidade": "Ganha bônus de combate (+2 na Habilidade) quando está posicionado em cima de árvores, de onde costuma arremessar lanças."}, {"habilidade": "Ataque com Adaga", "descricao_habilidade": "Ataque corpo a corpo com adaga (30/30), causando 1d3 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Homem-Sapo Capitão',
    'Humanoide',
    15,
    2,
    '',
    $ATTR${"CON": 14, "FOR": 14, "DEX": 10, "AGI": 10, "INT": 10, "WILL": 7, "PER": 10, "CAR": 5}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Espreitar nas Árvores", "descricao_habilidade": "Ganha bônus de combate (+2 na Habilidade) quando está posicionado em cima de árvores, de onde costuma arremessar lanças."}, {"habilidade": "Ataque com Adaga", "descricao_habilidade": "Ataque corpo a corpo com adaga (40/40), causando 1d3 + bônus de dano."}, {"habilidade": "Ataque com Lança Curta", "descricao_habilidade": "Ataque corpo a corpo ou à distância com lança curta (30/30), causando 1d6 + bônus de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Rã-Serpente',
    'Monstro',
    22,
    0,
    '',
    $ATTR${"CON": 17, "FOR": 12, "DEX": 0, "AGI": 7, "INT": 4, "WILL": 4, "PER": 7, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Toque Venenoso", "descricao_habilidade": "O mero toque na pele ou sangue da rã é perigoso. Qualquer ataque bem-sucedido contra ela em combate corpo a corpo exige que o atacante faça um Teste de Resistência; falha resulta em 1d6 pontos de dano que ignoram a Armadura do alvo."}, {"habilidade": "Ataque de Língua", "descricao_habilidade": "Ataque de língua (50/0) que causa 1 ponto de dano físico e injeta um veneno poderoso através de um espinho na ponta. A vítima deve realizar um Teste de Resistência: falha causa morte automática; sucesso resulta na perda de 1 PV por turno até a morte (curável apenas com a magia Cura Total)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sapo-Gigante',
    'Monstro',
    27,
    1,
    '',
    $ATTR${"CON": 17, "FOR": 20, "DEX": 2, "AGI": 7, "INT": 4, "WILL": 4, "PER": 7, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Abocanhar com a Língua", "descricao_habilidade": "Ataque de língua (65/0). Não causa dano inicial, mas, se acertar, arrasta a vítima para dentro de sua boca."}, {"habilidade": "Deglutir", "descricao_habilidade": "Uma vítima presa dentro da boca do Sapo-Gigante sofre 3d6 pontos de dano por turno até morrer ou se libertar. Para escapar, a vítima deve passar em um Teste resistido de Força contra a Força do Sapo-Gigante (FOR 20)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Catoblepas',
    'Monstro',
    35,
    2,
    '',
    $ATTR${"CON": 24, "FOR": 21, "DEX": 0, "AGI": 8, "INT": 6, "WILL": 6, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Regeneração Divina", "descricao_habilidade": "Se for derrotado, o Catoblepas regenera e volta à vida em poucos dias."}, {"habilidade": "Raio de Transformação", "descricao_habilidade": "Dispara um raio pelos olhos capaz de transformar a vítima em um homem-sapo. O efeito funciona como uma Magia de Transformação e exige um Teste de Resistência da vítima para ser negado. Alvos com Força de Vontade (WILL) igual ou superior a 16 são totalmente imunes."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Predador dos Sonhos',
    'Demônio',
    15,
    0,
    '10 M',
    $ATTR${"CON": 15, "FOR": 12, "DEX": 12, "AGI": 12, "INT": 14, "WILL": 16, "PER": 15, "CAR": 4}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Invasão Onírica e Posse", "descricao_habilidade": "Inicia o contato a menos de 10m de uma vítima que esteja dormindo de dia. Trava combates noite após noite no Mundo dos Sonhos. A cada vitória do predador, ele controla o corpo da vítima na noite seguinte (sem memória para a vítima) e exige um teste de Vontade/Resistência do alvo (-1 cumulativo a cada 3 vitórias do predador). Em caso de falha, a alma da vítima morre e o predador assume o corpo em definitivo. Se a vítima resistir por 10 dias, o predador desiste."}, {"habilidade": "Degeneração e Mutação do Hospedeiro", "descricao_habilidade": "Em um corpo possuído, assume seus atributos e vantagens. A cada 30 dias, sua FOR e AGI/DEX aumentam em +1, mas sua CON reduz em -1. Se CON chegar a 0, ele busca outro corpo. Se ficar sem corpo, morre até que alguém durma a menos de 10m de sua carcaça."}, {"habilidade": "Morte Diurna e Regeneração Noturna", "descricao_habilidade": "O corpo físico realmente morre e entra em putrefação durante o dia. Ao pôr-do-sol, ressuscita totalmente restaurado. Se despedaçado, a maior parte do cérebro regenera o corpo inteiro em 1 semana."}, {"habilidade": "Fome de Corações", "descricao_habilidade": "Sente necessidade insaciável de devorar corações. Perde 2 PVs para cada semana sem ingerir tecido cardíaco. Corações humanos restauram 2 PVs; corações de animais restauram 1 PV."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Predador-Toupeira',
    'Monstro',
    31,
    2,
    '5 M',
    $ATTR${"CON": 24, "FOR": 21, "DEX": 11, "AGI": 14, "INT": 3, "WILL": 8, "PER": 15, "CAR": 9}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Escavar", "descricao_habilidade": "Capaz de escavar terra ou rocha sólida a uma velocidade de 2,5 m/s devido à sua imensa força."}, {"habilidade": "Visão nas Trevas", "descricao_habilidade": "Olhos grandes e extremamente sensíveis que permitem enxergar perfeitamente na escuridão completa."}, {"habilidade": "Ataque de Garras", "descricao_habilidade": "Realiza até dois ataques de garras (45/40), causando 1d6+3 de dano cada."}, {"habilidade": "Ataque de Tentáculos", "descricao_habilidade": "Realiza até dois ataques com seus tentáculos espinhosos (60/20) com alcance de até 10 metros, causando 1d10 de dano cada."}, {"habilidade": "Constrição de Tentáculos", "descricao_habilidade": "Ao acertar um ataque de tentáculo, a vítima deve passar em um Teste de Força. Se falhar, fica presa, impedida de lutar, e sofre 1d6 de dano por turno até passar em um novo Teste de Força para se libertar."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Protodraco',
    'Monstro',
    18,
    1,
    '',
    $ATTR${"CON": 14, "FOR": 11, "DEX": 7, "AGI": 14, "INT": 3, "WILL": 3, "PER": 15, "CAR": 8}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar utilizando suas asas em formato de leque."}, {"habilidade": "Ataques Múltiplos Físicos", "descricao_habilidade": "Se não utilizar o seu ataque de Relâmpago, o protodraco pode realizar três ataques no mesmo turno: duas garras (55/40, dano 1d6+1) e uma mordida (50/30, dano 1d6)."}, {"habilidade": "Descarga de Relâmpago", "descricao_habilidade": "Dispara um relâmpago biológico através da cauda com alcance de 10 metros, causando 1d6+6 de dano. A vítima deve passar em um Teste de Resistência ou ficará paralisada por cerca de 10 minutos. Esta habilidade tem uma recarga de 6 horas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pteranodonte',
    'Monstro',
    14,
    0,
    '5 M',
    $ATTR${"CON": 11, "FOR": 11, "DEX": 3, "AGI": 13, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e planar sobre a água a uma velocidade de 5 m/s."}, {"habilidade": "Ataque de Garras", "descricao_habilidade": "Ataque físico de garras (50/40), causando 1d3 pontos de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pteros',
    'Humanoide',
    11,
    0,
    '10 M',
    $ATTR${"CON": 9, "FOR": 9, "DEX": 9, "AGI": 13, "INT": 9, "WILL": 9, "PER": 15, "CAR": 11}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar e realizar manobras complexas utilizando sua cauda e crista cartilaginosa a uma velocidade de 10 m/s."}, {"habilidade": "Ataque de Garras", "descricao_habilidade": "Ataque físico de garras (40/40) realizado com os pés durante voos rasantes, causando 1d3+1 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Pudim Negro',
    'Monstro',
    3,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque Corrosivo", "descricao_habilidade": "Ataque realizado por contato físico direto, causando 1d6 pontos de dano por corrosão por rodada. O ácido leva uma rodada para dissolver uma parte de uma armadura metálica."}, {"habilidade": "Divisão Celular", "descricao_habilidade": "Qualquer ataque físico ou elétrico bem-sucedido contra o Pudim Negro não causa dano; em vez disso, divide a criatura em duas criaturas menores. Cada metade possui os mesmos atributos do original, mas metade dos PVs atuais. Cada metade cresce de volta ao tamanho original em 1d6 horas por PV perdido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Quelonte',
    'Monstro',
    46,
    9,
    '',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 0, "AGI": 3, "INT": 2, "WILL": 2, "PER": 9, "CAR": 12}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque com bico afiado (20/0) causando 1d3+2 de dano físico."}, {"habilidade": "Montaria Selvagem", "descricao_habilidade": "Pode ser domesticado ou usado como montaria mesmo em estado selvagem, pois a carapaça possui saliências naturais que servem de apoio e a criatura não consegue remover cavaleiros de suas costas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Quimera',
    'Monstro',
    51,
    5,
    '',
    $ATTR${"CON": 40, "FOR": 40, "DEX": 4, "AGI": 11, "INT": 5, "WILL": 5, "PER": 21, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Múltiplos", "descricao_habilidade": "A criatura pode realizar até cinco ataques por turno utilizando suas armas naturais: duas garras, uma mordida de leão, uma mordida de dragão e uma marrada de bode."}, {"habilidade": "Ataque de Garras", "descricao_habilidade": "Ataque físico duplo com as garras (65/60) causando 1d6+5 de dano cada."}, {"habilidade": "Mordida de Leão", "descricao_habilidade": "Ataque físico com a cabeça de leão (70/0) causando 2d6 de dano."}, {"habilidade": "Mordida de Dragão", "descricao_habilidade": "Ataque físico com a cabeça de dragão (50/0) causando 3d6 de dano."}, {"habilidade": "Marrada de Bode", "descricao_habilidade": "Ataque físico com a cabeça de bode causando 1d6+5 de dano."}, {"habilidade": "Sopro de Chamas", "descricao_habilidade": "A cabeça de dragão vermelho cospe fogo à distância causando 6d6+6 de dano de fogo. Não requer teste para acertar; um teste de Esquiva bem-sucedido por parte da vítima reduz o dano à metade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Random',
    'Monstro',
    58,
    5,
    '',
    $ATTR${"CON": 38, "FOR": 41, "DEX": 9, "AGI": 8, "INT": 5, "WILL": 15, "PER": 21, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Percepção Cósmica", "descricao_habilidade": "Mesmo sem olhos, a criatura é capaz de perceber perfeitamente a presença de inimigos, inclusive aqueles que estejam escondidos ou invisíveis."}, {"habilidade": "Ataque de Punhos", "descricao_habilidade": "Realiza dois ataques por turno utilizando seus punhos massivos (65/60), causando 2d6+11 de dano físico cada."}, {"habilidade": "Disparar Rocha", "descricao_habilidade": "Realiza um ataque por turno expelindo uma imensa rocha a partir de suas mãos (65/0), causando 3d6 de dano."}, {"habilidade": "Instabilidade de Fraqueza", "descricao_habilidade": "A criatura é imune a quase todas as formas de dano físico e mágico. Sua única fraqueza muda toda vez que o monstro desperta de uma hibernação. O mestre deve rolar 2d6 na tabela para definir o único tipo de dano que o afetará normalmente (sofrendo IP 5): \n2) Corte\n3) Perfuração\n4) Contusão\n5) Explosão\n6) Calor/Fogo\n7) Frio/Gelo\n8) Luz\n9) Trevas\n10) Eletricidade\n11) Som/Vento\n12) Químico."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ratazana Comum',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de mordida (25/0) que causa 1d2 de dano. Há uma chance de 10% de transmitir doenças ao alvo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Ratazana Gigante',
    'Monstro',
    6,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 4, "DEX": 1, "AGI": 12, "INT": 1, "WILL": 1, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de mordida (35/0) que causa 1d3+1 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Rato da noite',
    'Morto-Vivo',
    3,
    0,
    '',
    $ATTR${"CON": 3, "FOR": 3, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de mordida (25/0) que causa 1d3 de dano. Há 10% de chance de infectar o alvo com doenças."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Rinoceronte da Savana',
    'Monstro',
    41,
    6,
    '20 M',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 3, "AGI": 11, "INT": 2, "WILL": 2, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Chifre", "descricao_habilidade": "Ataque físico com o chifre (65/0), causando 1d6+11 de dano."}, {"habilidade": "Arremetida em Corrida", "descricao_habilidade": "Ataque especial de investida em linha reta a até 20 km/h (50/0), aplicando um redutor de H-1 e causando 3d6+15 de dano de impacto."}, {"habilidade": "Atropelamento", "descricao_habilidade": "Ataque de área por esmagamento ao passar por cima de oponentes, causando dano equivalente à Força da criatura subtraído de 1d6 (35 - 1d6)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Rinoceronte Lanoso',
    'Monstro',
    45,
    7,
    '20 M',
    $ATTR${"CON": 41, "FOR": 41, "DEX": 3, "AGI": 11, "INT": 2, "WILL": 2, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Chifre", "descricao_habilidade": "Ataque físico com o chifre (60/0), causando 1d6+11 de dano."}, {"habilidade": "Arremetida em Corrida", "descricao_habilidade": "Ataque especial de investida em linha reta (H-1 para o teste), desferindo um golpe devastador com o chifre que causa dano baseado em sua Força somado a 3d6 (41 + 3d6)."}, {"habilidade": "Atropelamento", "descricao_habilidade": "Esmaga oponentes em seu caminho ao avançar, causando dano equivalente à sua Força subtraído de 1d6 (41 - 1d6)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Brontotério',
    'Monstro',
    47,
    6,
    '20 M',
    $ATTR${"CON": 43, "FOR": 43, "DEX": 3, "AGI": 11, "INT": 2, "WILL": 2, "PER": 10, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Chifre em Y", "descricao_habilidade": "Ataque físico com o chifre bifurcado (70/0), causando 1d6+13 de dano."}, {"habilidade": "Arremetida em Corrida", "descricao_habilidade": "Investida em linha reta (50/0) aplicando um redutor de H-1 e causando 3d6+15 de dano de impacto."}, {"habilidade": "Atropelamento", "descricao_habilidade": "Esmaga oponentes sob suas patas massivas ao avançar, causando dano equivalente à sua Força subtraído de 1d6 (43 - 1d6)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Salamandra de Fogo',
    'Monstro',
    28,
    3,
    '',
    $ATTR${"CON": 23, "FOR": 23, "DEX": 2, "AGI": 15, "INT": 1, "WILL": 1, "PER": 16, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Aura de Calor", "descricao_habilidade": "Emana calor constante que causa 1d3 pontos de dano por rodada a qualquer criatura a menos de 6 metros de distância, e 1d6 pontos de dano por rodada a quem estiver a menos de 1 metro."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de mordida (45/60) que causa 1d6 + bônus de dano."}, {"habilidade": "Bafo de Fogo", "descricao_habilidade": "Dispara um jato de escória quente pela boca causando 5d6+5 de dano de fogo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sátiro',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Disfarce Ilusório", "descricao_habilidade": "Pode assumir uma ilusão mágica para parecer completamente humano pelo tempo que desejar."}, {"habilidade": "Melodia de Fascinação", "descricao_habilidade": "Sátiros que possuam a perícia Artes podem utilizar um instrumento musical (geralmente uma flauta) para conjurar as magias 'O Canto da Sereia' e 'Fascinação' sem gasto de Pontos de Vida, utilizável exclusivamente contra mulheres."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Selako',
    'Monstro',
    28,
    3,
    '',
    $ATTR${"CON": 40, "FOR": 40, "DEX": 0, "AGI": 21, "INT": 1, "WILL": 1, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Percepção de Sangue", "descricao_habilidade": "Capaz de farejar e detectar a presença de sangue na água a até 1 km de distância."}, {"habilidade": "Frenesi Sangrento", "descricao_habilidade": "Em presença de sangue, o Selako entra em Fúria, atacando sem interrupção a cada turno até a morte do alvo ou a sua própria."}, {"habilidade": "Decisiva Mordida", "descricao_habilidade": "Ataque de mordida (65/0) que causa 4d6+4 de dano. Caso acerte, arranca um pedaço de carne da vítima, fazendo-a sangrar e perder 1 PV por turno até receber primeiros socorros."}, {"habilidade": "Pancada", "descricao_habilidade": "Ataque físico de impacto (50/0) causando 2d6+10 de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sereia',
    'Humanoide',
    1,
    0,
    '',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Metamorfose Anfíbia", "descricao_habilidade": "Ao sair completamente da água, mesmo contra sua vontade, a cauda da sereia transforma-se magicamente em pernas, permitindo que ela se passe por uma mulher humana normal na terra."}, {"habilidade": "O Canto da Sereia", "descricao_habilidade": "Capacidade natural de conjurar a magia 'O Canto da Sereia' sem custos de Pontos de Vida e de forma ilimitada. Alvos do sexo oposto sofrem um redutor de -3 em seu Teste de Resistência para resistir aos efeitos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Anaconda',
    'Animal',
    25,
    2,
    '',
    $ATTR${"CON": 30, "FOR": 30, "DEX": 0, "AGI": 9, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (65/0) que causa 1d3+2 de dano. Se for bem-sucedido, a anaconda prende a vítima e pode iniciar a habilidade Constrição no turno seguinte."}, {"habilidade": "Constrição", "descricao_habilidade": "Após um ataque bem-sucedido de Mordida, causa automaticamente 1d6+1 de dano por Força nos turnos seguintes, sem necessidade de testes e ignorando a armadura (IP) da vítima. Enquanto estiver presa, a vítima só pode atacar se passar em um Teste de Força e usando armas pequenas (dano máximo de 1d6 por Força). Ataques de aliados contra a serpente exigem Teste de Habilidade-1 ou causam metade do dano diretamente na vítima presa."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Píton do Deserto',
    'Animal',
    22,
    2,
    '',
    $ATTR${"CON": 25, "FOR": 20, "DEX": 0, "AGI": 9, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (45/0) que causa 1d3+2 de dano. Se for bem-sucedido, a serpente prende a vítima e pode iniciar a habilidade Constrição no turno seguinte."}, {"habilidade": "Constrição", "descricao_habilidade": "Após um ataque bem-sucedido de Mordida, causa automaticamente 1d6+2 de dano por Força nos turnos seguintes, sem necessidade de testes e ignorando a armadura (IP) da vítima. Enquanto estiver presa, a vítima só pode atacar se passar em um Teste de Força e usando armas pequenas (dano máximo de 1d6 por Força). Ataques de aliados contra a serpente exigem Teste de Habilidade-1 ou causam metade do dano diretamente na vítima presa."}, {"habilidade": "Camuflagem Desértica", "descricao_habilidade": "Quando enterrada na areia do deserto, a Píton torna-se totalmente indetectável, mesmo para criaturas que possuem Sentidos Especiais."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Damas da Morte',
    'Monstro',
    22,
    2,
    '',
    $ATTR${"CON": 30, "FOR": 26, "DEX": 0, "AGI": 9, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida Dupla", "descricao_habilidade": "A criatura realiza dois ataques de mordida por turno (55/0), cada um causando 1d3+4 de dano. Se ao menos um deles for bem-sucedido, ela prende a vítima e pode iniciar a habilidade Constrição no turno seguinte."}, {"habilidade": "Constrição", "descricao_habilidade": "Após um ataque bem-sucedido de Mordida, causa automaticamente 1d6+3 de dano por Força nos turnos seguintes, sem necessidade de testes e ignorando a armadura (IP) da vítima. Enquanto estiver presa, a vítima só pode atacar se passar em um Teste de Força e usando armas pequenas (dano máximo de 1d6 por Força). Ataques de aliados contra a serpente exigem Teste de Habilidade-1 ou causam metade do dano diretamente na vítima presa."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cascavel',
    'Animal',
    8,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 3, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (45/0) que causa 1d2 pontos de dano e injeta uma peçonha que exige um Teste de Resistência da vítima para não ser envenenada."}, {"habilidade": "Veneno Mortal", "descricao_habilidade": "Se a vítima falhar no Teste de Resistência contra a Mordida, ela é envenenada. Sofre um redutor temporário de -1 em todas as suas Características e perde 1 PV por rodada até a morte ou cura. Sofre 1d6 de dano por rodada (um teste de CON por rodada reduz o dano daquela rodada pela metade) até o máximo de 6d6 de dano acumulado. Pode ser detido com um teste bem-sucedido de Medicina (Habilidade+1) ou magia de Cura (que apenas interrompe o veneno e não restaura PV)."}, {"habilidade": "Guiso de Alerta", "descricao_habilidade": "Quando ameaçada, a cascavel faz soar o guiso de sua cauda como aviso. Ela não atacará no primeiro turno da ameaça, desferindo o bote somente no turno seguinte caso o agressor não se afaste."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Naja',
    'Animal',
    8,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 3, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (45/0) que causa 1d2 pontos de dano e injeta uma peçonha altamente letal."}, {"habilidade": "Veneno Mortal Concentrado", "descricao_habilidade": "Se a vítima falhar no Teste de Resistência contra a Mordida, ela é envenenada. Sofre um redutor temporário de -1 em todas as Características e perde 2 PV por rodada até a morte ou cura. Sofre 1d6 de dano por rodada (um teste de CON por rodada reduz o dano pela metade) até o limite máximo de 7d6 de dano acumulado. Pode ser detido com teste de Medicina (Habilidade+1) ou magia de Cura (que apenas interrompe o veneno, sem recuperar PV)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cuspideira',
    'Animal',
    8,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 3, "DEX": 0, "AGI": 12, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (45/0) que causa 1d2 pontos de dano e injeta o veneno padrão."}, {"habilidade": "Cuspir Veneno", "descricao_habilidade": "O veneno disparado causa efeito de Paralisia na vítima."}, {"habilidade": "Veneno Paralisante", "descricao_habilidade": "O veneno expelido pela cuspideira possui propriedades paralisantes em vez de letais diretas, agindo de forma idêntica à Vantagem Paralisia do sistema."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Serpente Marinha',
    'Animal',
    9,
    0,
    '',
    $ATTR${"CON": 6, "FOR": 3, "DEX": 0, "AGI": 17, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (45/0) que causa 1d2 pontos de dano e injeta uma peçonha oceânica extremamente destrutiva."}, {"habilidade": "Veneno Marinho Fulminante", "descricao_habilidade": "Se a vítima falhar no Teste de Resistência contra a Mordida, ela é envenenada. Sofre um redutor temporário de -1 em todas as Características e perde 3 PV por rodada até morrer ou ser curada. Sofre 1d6 de dano por rodada (teste de CON por rodada reduz o dano pela metade) até atingir o teto drástico de 10d6 de dano acumulado. Pode ser interrompido com teste de Medicina (Habilidade+1) ou magia de Cura (que serve apenas para cessar a progressão do veneno)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Cobra-Rei',
    'Animal',
    13,
    1,
    '',
    $ATTR${"CON": 11, "FOR": 13, "DEX": 0, "AGI": 7, "INT": 1, "WILL": 1, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico (55/0) que causa 1d2 de dano e introduz o veneno da criatura. Se for bem-sucedido, o monstro também aprisiona o alvo para aplicar a Constrição no turno seguinte."}, {"habilidade": "Veneno Mortal", "descricao_habilidade": "Caso a vítima falhe no Teste de Resistência contra a Mordida, é envenenada. Sofre um redutor temporário de -1 em todas as suas Características e perde 1 PV por rodada até ser curada ou morrer. Sofre 1d6 de dano por rodada (um teste de CON por rodada reduz o dano daquela rodada pela metade) até o limite máximo de 3d6 de dano. Pode ser contido com teste de Medicina (Habilidade+1) ou qualquer magia de Cura (que interrompe o efeito sem regenerar PV)."}, {"habilidade": "Constrição", "descricao_habilidade": "Ataque automático de esmagamento desferido após a mordida. Causa 1d6+3 de dano por rodada, sem necessidade de novos testes de ataque e impedindo a vítima de absorver o dano com testes de Armadura/IP."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Siba Gigante',
    'Monstro',
    38,
    8,
    '',
    $ATTR${"CON": 36, "FOR": 30, "DEX": 3, "AGI": 9, "INT": 1, "WILL": 1, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Camuflagem de Sangue Frio", "descricao_habilidade": "A criatura possui 75% de invisibilidade devido à sua altíssima capacidade de mudar de cor em frações de segundo e mimetizar o ambiente, inclusive adotando textura rochosa em sua pele. Por ser de sangue frio, sua temperatura corporal iguala-se à do ambiente, tornando-a imune a detecção por Infravisão, Ver o Invisível ou Radar."}, {"habilidade": "Luzes Hipnóticas", "descricao_habilidade": "Luzes não mágicas que pulsam pelo corpo formando padrões intrincados. Qualquer criatura que olhar para a siba deve realizar um Teste de Resistência (WILL) a cada rodada. Em caso de falha, fica hipnotizada/encantada (efeito idêntico à magia Fascinação) por 1d6 rodadas, limitando-se apenas a admirar o brilho."}, {"habilidade": "Laçada de Tentáculos Longos", "descricao_habilidade": "A siba pode disparar dois tentáculos longos e finos ocultos sob os demais (ataque 30/0). Não causam dano imediato (1 pt de impacto), mas forçam a vítima a passar em um Teste de Força. Em caso de falha, o alvo é arrastado em direção ao seu bico."}, {"habilidade": "Mordida de Bico e Esmagamento", "descricao_habilidade": "Ataque físico (45/0) que causa 2d6 de dano. Se a vítima tiver sido arrastada pelos tentáculos longos, ela passa a sofrer automaticamente o dano de Força+1d6 por rodada enquanto for mantida presa pela musculatura dos outros tentáculos (que possuem FOR 5)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Slark',
    'Monstro',
    9,
    0,
    '5 M',
    $ATTR${"CON": 9, "FOR": 7, "DEX": 7, "AGI": 9, "INT": 5, "WILL": 5, "PER": 14, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico simples com suas garras (35/0) causando 1d3 pontos de dano."}, {"habilidade": "Emboscada Descendente", "descricao_habilidade": "O ataque inicial do slark costuma ser uma queda surpresa do teto sobre sua presa. Esse bote causa 1d6 de dano de impacto imediato."}, {"habilidade": "Saliva Apaga-Tochas", "descricao_habilidade": "Enquanto espreitam do teto de túneis, os slarks podem cuspir uma saliva grossa e gosmenta para extinguir as tochas dos aventureiros. A vítima pode evitar o efeito passando em um Teste de Habilidade."}, {"habilidade": "Escalar Paredes", "descricao_habilidade": "O slark pode caminhar livremente por tetos e paredes com velocidade de 5m/s (mas é incapaz de lutar enquanto realiza essa movimentação)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Shimay',
    'Demônio',
    20,
    3,
    '',
    $ATTR${"CON": 12, "FOR": 15, "DEX": 15, "AGI": 13, "INT": 6, "WILL": 6, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Disparo de Hastes Ácidas", "descricao_habilidade": "Ataque à distância (60/0) disparando as hastes espinhosas de suas costas. Causa 4d6 de dano no total (2d6 físicos + 2d6 de ácido concentrado). O ácido derrete metal e ignora completamente o IP/Armadura do alvo, agindo como se a vítima tivesse Vulnerabilidade a Químico (personagens com Armadura Extra contra químico podem realizar um Teste Normal; Invulnerabilidade funciona normalmente)."}, {"habilidade": "Golpe de Arco", "descricao_habilidade": "Ataque em combate corporal (40/40) utilizando sua estrutura óssea do braço esquerdo como arma contundente, causando 1d6 de dano físico (ou 2d6 conforme a força do golpe)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Shinobi',
    'Demônio',
    22,
    3,
    '',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 13, "AGI": 16, "INT": 13, "WILL": 13, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Manto de Disfarce", "descricao_habilidade": "O shinobi pode se disfarçar como um humano vestindo um manto. O disfarce funciona perfeitamente à distância ou sob más condições de visibilidade (escuridão, chuva, neblina). Um olhar cuidadoso e próximo revela sua verdadeira face de inseto."}, {"habilidade": "Voo e Escalar Paredes", "descricao_habilidade": "O demônio é capaz de voar e caminhar livremente por tetos e paredes verticais."}, {"habilidade": "Garras", "descricao_habilidade": "Ataque físico duplo (50/50) com suas garras afiadas, causando 2d6 de dano por golpe."}, {"habilidade": "Mordida Peçonhenta", "descricao_habilidade": "Ataque físico (65/0) com suas mandíbulas que causa 1d6+1 de dano. Caso cause dano, a vítima deve passar em um Teste de Resistência; em caso de falha, sofre um dano extra e imediato de 2d6 de veneno (que não pode ser absorvido por IP ou armadura)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Soldados-Mortos',
    'Morto-Vivo',
    22,
    3,
    '',
    $ATTR${"CON": 18, "FOR": 18, "DEX": 13, "AGI": 14, "INT": 0, "WILL": 0, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque com Arma", "descricao_habilidade": "Realiza dois ataques por turno (60/40) utilizando suas armas de combate equipadas, causando o dano base da arma somado aos bônus de Força."}, {"habilidade": "Resistência Espiritual Ampliada", "descricao_habilidade": "Garante ao soldado-morto um bônus de +1 (+5% de chance) em seus testes de Resistência contra tentativas de Esconjuro de Mortos-Vivos."}, {"habilidade": "Vontade de Ferro", "descricao_habilidade": "A fixação de combate protege a criatura contra dominação, exigindo conjuradores extremamente poderosos. O soldado-morto recebe um bônus de R+4 em testes para resistir a magias ou habilidades de Controle de Mortos-Vivos."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Sprites',
    'Fada',
    1,
    0,
    '5 M',
    $ATTR${"CON": 0, "FOR": 0, "DEX": 0, "AGI": 0, "INT": 0, "WILL": 0, "PER": 0, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Magia Inata", "descricao_habilidade": "Todos os sprites possuem habilidades mágicas naturais para conjurar feitiços, embora raramente desenvolvam novas magias devido à falta de disciplina."}, {"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar livremente utilizando suas asas de inseto."}, {"habilidade": "Morte por Ruptura", "descricao_habilidade": "Um sprite morre imediatamente ao entrar em qualquer área sob efeito da Ruptura. Poucas rodadas após falecer, seu corpo se desfaz em poeira brilhante, tornando impossível a ressurreição tradicional (apenas a magia Desejo pode trazê-lo de volta)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Carangueijo da Ruptura',
    'Demônio',
    60,
    10,
    '',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 6, "AGI": 12, "INT": 6, "WILL": 6, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Pinças", "descricao_habilidade": "Realiza dois ataques de pinça por turno (55/45) que causam 5d6 de dano cada. Possui efeito decapante/cortante (Vorpal). Se acertar, tenta agarrar a vítima."}, {"habilidade": "Camuflagem Ácida", "descricao_habilidade": "Sua couraça escarlate confere camuflagem perfeita dentro de rios e lagos de ácido da Ruptura. Quando imóvel nessas condições, torna-se quase invisível (exige-se Teste de Habilidade -2 dos oponentes para percebê-lo)."}, {"habilidade": "Borrifo de Ácido", "descricao_habilidade": "Dispara um jato de ácido concentrado a até 15 metros de distância, causando 7d6 pontos de dano químico. Alvos podem realizar um teste de Esquiva para reduzir o dano à metade. Pode ser usado até 3 vezes por dia."}, {"habilidade": "Salva de Espinhos", "descricao_habilidade": "Quando acuada, a criatura dispara espinhos em todas as direções em um raio de 15 metros. Atinge todos os alvos na área disparando 1d6 espinhos contra cada um (acerto automático). Cada espinho causa 1d6+2 de dano físico e inocula veneno paralisante (vítimas devem passar em Teste de Resistência ou ficam paralisadas por 2d6 turnos). Pode ser usado até 3 vezes por dia."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Rei homem-formiga da Ruptura',
    'Demônio',
    25,
    4,
    '',
    $ATTR${"CON": 17, "FOR": 17, "DEX": 12, "AGI": 17, "INT": 6, "WILL": 10, "PER": 16, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico (55/45) desferido com a garra do braço esquerdo, causando 3d6 de dano."}, {"habilidade": "Esmagamento de Mandíbulas", "descricao_habilidade": "Ataque físico (65/0) desferido com o bico/mandíbulas, causando 2d6 de dano."}, {"habilidade": "Pinças Esmagadoras", "descricao_habilidade": "Ataca utilizando as duas imensas pinças do lado direito. Causa dano equivalente à sua Força com cada uma delas e inicia um teste de agarramento."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Tasloi',
    'Humanoide',
    12,
    0,
    '',
    $ATTR${"CON": 7, "FOR": 7, "DEX": 11, "AGI": 11, "INT": 8, "WILL": 8, "PER": 9, "CAR": 12}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Briga", "descricao_habilidade": "Ataque físico de combate corpo a corpo (25/30) que causa 1d3 de dano físico."}, {"habilidade": "Pés Preênseis", "descricao_habilidade": "Seus pés ágeis possuem a mesma capacidade motora e de preensão que as mãos, permitindo segurar ou manipular objetos com facilidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Tatu-Montanha',
    'Monstro',
    70,
    10,
    '',
    $ATTR${"CON": 55, "FOR": 55, "DEX": 0, "AGI": 5, "INT": 1, "WILL": 1, "PER": 9, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Esmagamento", "descricao_habilidade": "Esmaga o oponente causando 2d6+2 pontos de dano físico por rodada."}, {"habilidade": "Retrair e Contra-atacar", "descricao_habilidade": "Ao ser atacado, o tatu-montanha recolhe-se sob sua carapaça protetora e tenta golpear o agressor desferindo ataques com sua cauda espinhosa."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Tentacute',
    'Animal',
    2,
    0,
    '',
    $ATTR${"CON": 2, "FOR": 2, "DEX": 2, "AGI": 15, "INT": 2, "WILL": 2, "PER": 15, "CAR": 17}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Agilidade Arborícola", "descricao_habilidade": "O tentacute possui extrema agilidade e velocidade de locomoção quando está sobre as árvores (recebendo Habilidade 4 para fins de movimentação e fuga)."}, {"habilidade": "Cleptomania de Itens Brilhantes", "descricao_habilidade": "Atraído por objetos pequenos e brilhantes, como moedas e gemas, o tentacute tentará roubá-los e escondê-los em sua toca no topo das árvores."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Terizinossauro',
    'Monstro',
    30,
    1,
    '',
    $ATTR${"CON": 20, "FOR": 30, "DEX": 9, "AGI": 14, "INT": 1, "WILL": 1, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques por rodada com as garras. Ataque: 60/60. Dano: 2d6 (ou Força + 1d6 no texto descritivo)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com mordida potente. Ataque: 40/0. Dano: 1d6+9 (ou Força no texto descritivo)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Tigre-de-ilusões',
    'Monstro',
    31,
    0,
    '',
    $ATTR${"CON": 28, "FOR": 30, "DEX": 3, "AGI": 18, "INT": 3, "WILL": 7, "PER": 18, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Múltiplos Ataques", "descricao_habilidade": "A fera pode realizar no máximo 8 ataques por turno combinando suas armas naturais disponíveis de acordo com sua anatomia variável."}, {"habilidade": "Garras", "descricao_habilidade": "Ataques realizados através de suas patas (de 4 a 6 garras). Ataque: 60/40. Dano: 2d6 (ou Força - 1d6 no texto descritivo)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataques com suas mandíbulas (de 1 a 3 cabeças). Ataque: 40/0. Dano: 1d10+1 (ou Força no texto descritivo)."}, {"habilidade": "Tentáculos", "descricao_habilidade": "Ataques com apêndices elásticos (de 1 a 6 tentáculos). Causa dano por Força - 1d6."}, {"habilidade": "Corpo Desfocado", "descricao_habilidade": "Qualquer tipo de Sentido Especial falha contra o tigre. Atacá-lo exige sempre um teste de Habilidade com redutor de -2 (H-2). Magias ou ataques que acertam automaticamente só o atingem com um resultado de 1 ou 2 em um dado de 6 lados (1d6)."}, {"habilidade": "Teleporte", "descricao_habilidade": "Capacidade inerente de teleportar-se, tornando impossível prendê-lo em armadilhas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Toscos',
    'Construto',
    19,
    1,
    '',
    $ATTR${"CON": 16, "FOR": 18, "DEX": 8, "AGI": 8, "INT": 1, "WILL": 1, "PER": 7, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataques Desarmados", "descricao_habilidade": "Quando desarmado, o tosco pode realizar até três ataques por rodada utilizando garras e mordida. Ataque: 50/50. Dano: 1d6+2 (ou Força - 1d6)."}, {"habilidade": "Sentidos Sobrenaturais", "descricao_habilidade": "O tosco é capaz de enxergar no escuro, ver coisas invisíveis e possui a habilidade natural de Detecção de Magia."}, {"habilidade": "Bússola do Criador", "descricao_habilidade": "O tosco sempre sabe dizer com precisão em qual direção e distância seu mestre criador se encontra."}, {"habilidade": "Adaptador", "descricao_habilidade": "Capacidade instintiva de lutar perfeitamente com qualquer arma física em mãos, mesmo aquelas de formatos bizarros e inutilizáveis para outras criaturas."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'T-Rex',
    'Monstro',
    55,
    3,
    '',
    $ATTR${"CON": 46, "FOR": 43, "DEX": 3, "AGI": 8, "INT": 1, "WILL": 1, "PER": 6, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque devastador com sua mandíbula musculosa. Ataque: 60/20. Dano: 4d6+6 (ou Força no texto descritivo)."}, {"habilidade": "Pisotear e Imobilizar", "descricao_habilidade": "Utiliza suas poderosas patas traseiras para correr em alta velocidade (estimada em até 50km/h) e imobilizar presas pequenas ou fracas pisando nelas. Para escapar da imobilização, a vítima deve passar em um Teste de Força."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Triceratops',
    'Monstro',
    55,
    6,
    '',
    $ATTR${"CON": 46, "FOR": 43, "DEX": 3, "AGI": 8, "INT": 1, "WILL": 1, "PER": 6, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Chifres", "descricao_habilidade": "Ataque básico utilizando seus chifres frontais. Ataque: 60/20. Dano: 3d6+6 (ou Força+1d6 para cabeçada no texto descritivo)."}, {"habilidade": "Carga", "descricao_habilidade": "Ataque Especial que consiste em correr e arremeter contra o alvo a até 20 km/h. Ataque: 50/0. Dano: 5d6+6 (ou Força+3d6 no texto descritivo, com o redutor normal de H-1)."}, {"habilidade": "Atropelamento", "descricao_habilidade": "Causa dano por Força-1d6 ao passar por cima de oponentes durante o movimento."}, {"habilidade": "Escudo Ósseo", "descricao_habilidade": "A crista óssea protege sua cabeça e pescoço. Pode ser usada como um escudo normal, oferecendo a capacidade de Deflexão para proteger a si mesmo ou a quem o estiver cavalgando."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Trobos',
    'Monstro',
    35,
    2,
    '',
    $ATTR${"CON": 36, "FOR": 31, "DEX": 2, "AGI": 10, "INT": 1, "WILL": 1, "PER": 6, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Cabeçada", "descricao_habilidade": "Golpe desferido com seus chifres. Ataque: 50/0. Dano: 1d6+3."}, {"habilidade": "Montaria de Longo Curso", "descricao_habilidade": "São montarias muito confortáveis devido ao tronco largo e depósitos de gordura. Embora lentos se comparados a cavalos, demoram muito mais para se cansar, sendo capazes de andar de oito a dez vezes mais tempo antes de precisar de descanso."}, {"habilidade": "Ponto Fraco (Equilíbrio Lento)", "descricao_habilidade": "O trobo possui dificuldade em ajustar seu equilíbrio corporal rapidamente. Qualquer ataque ou manobra que tenha como objetivo desestabilizar a criatura constantemente fará com que ela caia no chão."}, {"habilidade": "Resistência Mágica Superior", "descricao_habilidade": "Trobos são naturalmente mais resistentes a efeitos e magias do que animais comuns."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Trogloditas',
    'Humanoide',
    18,
    2,
    '',
    $ATTR${"CON": 16, "FOR": 18, "DEX": 13, "AGI": 14, "INT": 11, "WILL": 14, "PER": 14, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico básico utilizando suas garras naturais. Ataque: 50/50. Dano: 1d6+2."}, {"habilidade": "Ataque com Arma", "descricao_habilidade": "Ataque utilizando armas fabricadas roubadas (comumente lanças ou dardos). Ataque: 50/50. Dano: de acordo com a arma utilizada."}, {"habilidade": "Camuflagem Camaleônica", "descricao_habilidade": "A criatura consegue alterar a cor de sua pele para se misturar ao ambiente rochoso ou escuro, tornando-se quase impossível de ser notada à noite."}, {"habilidade": "Nuvem de Óleo Fétido", "descricao_habilidade": "Quando irritado, secreta através da pele um óleo de odor insuportável. Qualquer humano ou semi-humano em combate fechado (ou a até 1m) deve realizar um Teste de Resistência; em caso de falha, perde temporariamente 1 ponto de Força por 10 rodadas. Limitação: utilizável apenas uma vez a cada 24 horas."}, {"habilidade": "Vulnerabilidade ao Frio", "descricao_habilidade": "Por possuírem sangue frio, são anatomicamente mais vulneráveis a climas gélidos e a magias baseadas em frio."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Troll do Pântano',
    'Humanoide',
    18,
    2,
    '',
    $ATTR${"CON": 24, "FOR": 27, "DEX": 7, "AGI": 8, "INT": 4, "WILL": 4, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza ataques cortantes com suas garras naturais. Ataque: 60/50. Dano: 2d6+4 (ou dano por Força)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas presas. Ataque: 50/0. Dano: 1d10 (ou Força + 1d6)."}, {"habilidade": "Regeneração de Combate", "descricao_habilidade": "A criatura recupera 2 PVs por turno (ou 1 PV por rodada). Mesmo se for reduzido a 0 PVs, seus restos continuarão se regenerando até reconstituir o monstro por completo."}, {"habilidade": "Vulnerabilidade a Fogo e Ácido", "descricao_habilidade": "O troll não consegue regenerar danos causados por ataques baseados em fogo ou ácido. Esta é a única forma de matá-lo definitivamente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Troll Ghillanin',
    'Humanoide',
    18,
    2,
    '',
    $ATTR${"CON": 24, "FOR": 27, "DEX": 7, "AGI": 8, "INT": 4, "WILL": 4, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque básico com as garras. Ataque: 60/50. Dano: 2d6+4 (ou dano por Força)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com as presas. Ataque: 50/0. Dano: 1d10 (ou Força + 1d6)."}, {"habilidade": "Regeneração de Combate", "descricao_habilidade": "Recupera 2 PVs por turno. Não se regenera de danos por fogo ou ácido."}, {"habilidade": "Hipersensibilidade à Luz Solar", "descricao_habilidade": "Extremamente sensível à luz do dia. Sofre 1 ponto de dano por turno quando tocado diretamente pelos raios solares."}, {"habilidade": "Vulnerabilidade a Fogo e Ácido", "descricao_habilidade": "Não regenera danos causados por fogo ou ácido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Troll Glacioli',
    'Humanoide',
    18,
    2,
    '',
    $ATTR${"CON": 24, "FOR": 27, "DEX": 7, "AGI": 8, "INT": 4, "WILL": 4, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque básico com as garras. Ataque: 60/50. Dano: 2d6+4 (ou dano por Força)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com as presas. Ataque: 50/0. Dano: 1d10 (ou Força + 1d6)."}, {"habilidade": "Regeneração de Combate", "descricao_habilidade": "Recupera 2 PVs por turno. Não se regenera de danos por fogo ou ácido."}, {"habilidade": "Absorção de Frio", "descricao_habilidade": "Além de imune, o Glacioli absorve o dano de ataques ou magias baseadas em frio. Esse dano é convertido em PVs extras que aumentam o seu tamanho. Para cada 5 PVs excedentes adquiridos dessa forma, a criatura ganha temporariamente +1 em Força (FOR), +1 em Constituição (CON) e +1 de Armadura (IP)."}, {"habilidade": "Vulnerabilidade a Fogo e Ácido", "descricao_habilidade": "Não regenera danos causados por fogo ou ácido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Troll Vrakoll',
    'Humanoide',
    18,
    2,
    '',
    $ATTR${"CON": 24, "FOR": 27, "DEX": 7, "AGI": 8, "INT": 4, "WILL": 4, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque básico com as garras. Ataque: 60/50. Dano: 2d6+4 (ou dano por Força)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com as presas. Ataque: 50/0. Dano: 1d10 (ou Força + 1d6)."}, {"habilidade": "Regeneração de Combate", "descricao_habilidade": "Recupera 2 PVs por turno. Não se regenera de danos por fogo ou ácido."}, {"habilidade": "Anfíbio", "descricao_habilidade": "A criatura é perfeitamente capaz de respirar, viver e se locomover sob a água sem sofrer penalidades."}, {"habilidade": "Sentidos Especiais (Radar)", "descricao_habilidade": "Possui a capacidade de perceber o ambiente tridimensionalmente por meio de ecolocalização ou ondas físicas na água."}, {"habilidade": "Vulnerabilidade a Fogo e Ácido", "descricao_habilidade": "Não regenera danos causados por fogo ou ácido."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Troll Gigante',
    'Humanoide',
    41,
    3,
    '',
    $ATTR${"CON": 34, "FOR": 37, "DEX": 7, "AGI": 8, "INT": 4, "WILL": 4, "PER": 14, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataques cortantes com suas garras naturais. Ataque: 60/50. Dano: 2d6+9 (ou dano baseado em Força)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas presas poderosas. Ataque: 55/0. Dano: 2d10 (ou Força - 1)."}, {"habilidade": "Regeneração Aprimorada", "descricao_habilidade": "O troll gigante recupera 3 PVs por rodada. Mesmo se for reduzido a 0 PVs, seus restos se regeneram até reconstituírem a criatura por completo, exceto por danos provocados por fogo ou ácido."}, {"habilidade": "Vulnerabilidade a Fogo e Ácido", "descricao_habilidade": "O troll gigante é incapaz de regenerar danos causados por fogo ou ácido. Esta é a única maneira de matá-lo de forma definitiva."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso Negro',
    'Monstro',
    40,
    1,
    '',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 3, "AGI": 8, "INT": 2, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques rápidos com as garras. Ataque: 60/50. Dano: 1d6+10 (ou Força - 1d6)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas potentes mandíbulas. Ataque: 50/0. Dano: 1d10 (ou Força)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso Marrom',
    'Monstro',
    40,
    1,
    '',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 3, "AGI": 8, "INT": 2, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques rápidos com as garras. Ataque: 60/50. Dano: 1d6+10 (ou Força - 1d6)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas potentes mandíbulas. Ataque: 50/0. Dano: 1d10 (ou Força)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso-Folhagem',
    'Monstro',
    40,
    1,
    '',
    $ATTR${"CON": 35, "FOR": 35, "DEX": 3, "AGI": 8, "INT": 2, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques rápidos com as garras. Ataque: 65/45. Dano: 1d6+9 (ou Força - 1d6)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas mandíbulas. Ataque: 50/0. Dano: 1d10 (ou Força)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso Branco',
    'Monstro',
    45,
    2,
    '',
    $ATTR${"CON": 40, "FOR": 40, "DEX": 3, "AGI": 8, "INT": 2, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques rápidos com as garras. Ataque: 65/45. Dano: 1d6+11 (ou Força - 1d6)."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com suas mandíbulas adaptadas. Ataque: 50/0. Dano: 1d10+2 (ou Força)."}, {"habilidade": "Anfíbio", "descricao_habilidade": "A criatura é uma excelente nadadora, capaz de mover-se e respirar eficientemente sob a água gélida."}, {"habilidade": "Armadura Extra (Frio/Gelo)", "descricao_habilidade": "O urso branco possui extrema resistência fisiológica contra ataques e danos baseados em frio ou gelo."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso Panda',
    'Monstro',
    27,
    0,
    '',
    $ATTR${"CON": 27, "FOR": 27, "DEX": 5, "AGI": 9, "INT": 3, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque de garras focado em autodefesa. Ataque: 35/35. Dano: 1d6+6."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque básico de mordida. Ataque: 50/0. Dano: 1d6+2."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Urso das Cavernas',
    'Monstro',
    50,
    3,
    '',
    $ATTR${"CON": 43, "FOR": 43, "DEX": 3, "AGI": 8, "INT": 2, "WILL": 2, "PER": 14, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Realiza dois ataques violentos com suas grandes garras. Ataque: 60/50. Dano: 2d6+10."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque cortante com sua mordida esmagadora. Ataque: 50/0. Dano: 1d10+4."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Unicórnio',
    'Monstro',
    27,
    0,
    '',
    $ATTR${"CON": 27, "FOR": 17, "DEX": 0, "AGI": 9, "INT": 9, "WILL": 14, "PER": 14, "CAR": 20}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque de Chifre", "descricao_habilidade": "Golpe defensivo com seu chifre dourado. Ataque: 45/0. Dano: 1d10+3."}, {"habilidade": "Cura Sagrada Natural", "descricao_habilidade": "Capacidade inerente de curar ferimentos e enfermidades sem custo de energia ou Pontos de Vida."}, {"habilidade": "Teletransporte Natural", "descricao_habilidade": "O unicórnio pode utilizar qualquer magia de teleportação de forma natural, sem gastar Pontos de Vida."}, {"habilidade": "Aceleração", "descricao_habilidade": "A criatura consegue atingir altas velocidades de corrida rapidamente."}, {"habilidade": "Sentidos Especiais (Todos)", "descricao_habilidade": "Possui percepção extra-sensorial e sentidos biológicos aguçados em níveis máximos."}, {"habilidade": "Pacifismo", "descricao_habilidade": "A criatura recusa-se a engajar em combates ativos, optando por fugir imediatamente diante de qualquer ameaça ou agressão."}, {"habilidade": "Dependência do Chifre", "descricao_habilidade": "Caso seu chifre seja removido, a criatura perde a fonte de seus poderes e passa a perder constantemente 1 PV por hora até a morte."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Vampiro',
    'Morto-Vivo',
    41,
    3,
    '',
    $ATTR${"CON": 26, "FOR": 26, "DEX": 18, "AGI": 26, "INT": 16, "WILL": 16, "PER": 20, "CAR": 10}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corporal utilizando suas garras afiadas. Ataque: 80/90 (x2). Dano: 1d6+8."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque com as presas para sugar o sangue da vítima. Ataque: 45/0. Dano: Especial (conforme a mecânica de drenagem de vida do sistema)."}, {"habilidade": "Disfarce Humano", "descricao_habilidade": "Se não possuírem a característica Monstruosa, vampiros podem se passar por humanos comuns sem dificuldades."}, {"habilidade": "Forma de Névoa (Poder Opcional)", "descricao_habilidade": "O vampiro se transforma em névoa. Nesta forma, adquire Levitação, torna-se imune a ataques físicos normais (podendo ser ferido apenas por magia e armas mágicas), mas fica impossibilitado de atacar ou conjurar magias."}, {"habilidade": "Formas Alternativas (Poder Opcional)", "descricao_habilidade": "Permite que o vampiro se transforme fisicamente em um lobo-das-cavernas ou em um morcego-gigante."}, {"habilidade": "Imortal (Poder Opcional)", "descricao_habilidade": "Caso seja destruído, o vampiro regenera-se e desperta 2d6 noites mais tarde em sua tumba ou local de repouso. Só pode ser morto em definitivo por exposição solar direta."}, {"habilidade": "Clericato das trevas (Poder Opcional)", "descricao_habilidade": "Atua como clérigo da Deusa das Trevas. Recebe Focus +1 em Trevas, Controle de Mortos-Vivos e torna-se completamente imune a efeitos de Esconjuro e Controle de Mortos-Vivos."}, {"habilidade": "Dependência de Sangue", "descricao_habilidade": "O vampiro precisa matar um ser senciente (humano, elfo, anão, etc.) periodicamente para se alimentar. A privação desta essência vital provoca fraqueza progressiva até a sua destruição definitiva."}, {"habilidade": "Monstruoso (Fraqueza Opcional)", "descricao_habilidade": "Apresenta feições repulsivas de morcego e presas avantajadas que impossibilitam o disfarce em sociedade, denunciando imediatamente sua natureza vampírica."}, {"habilidade": "Temores Vampíricos (Fraqueza Opcional)", "descricao_habilidade": "Exposição ao cheiro de alho, contato com água benta, visão de fogo ou de símbolos religiosos força o vampiro a sofrer os efeitos da magia Pânico."}, {"habilidade": "Invulnerabilidade (Poder Opcional)", "descricao_habilidade": "O vampiro torna-se imune a todas as formas de dano físico comum, podendo ser ferido apenas por fogo, magia e armas mágicas."}, {"habilidade": "Sensibilidade à Luz Solar", "descricao_habilidade": "Exposição direta aos raios solares causa a perda de 1 PV por turno (não regenerável) até que a criatura vire cinzas. Sob nuvens densas ou com o uso de vestes pesadas, o dano é reduzido para 1 PV por minuto."}, {"habilidade": "Vulnerabilidade à Água (Fraqueza Opcional)", "descricao_habilidade": "Obtém sempre o resultado mínimo em rolagens de Armadura contra ataques baseados em água. Adicionalmente, perde 1 PV por turno se for submerso em água corrente."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Varano de Krah',
    'Monstro',
    26,
    3,
    '',
    $ATTR${"CON": 26, "FOR": 21, "DEX": 3, "AGI": 14, "INT": 1, "WILL": 1, "PER": 20, "CAR": 3}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico de combate corpo a corpo. Dano 1d6+1. Não pode ser desferido contra o mesmo alvo do ataque de cauda na mesma rodada."}, {"habilidade": "Cauda", "descricao_habilidade": "Ataque de varredura com a cauda. Dano 1d6+4. Não pode ser desferido contra o mesmo alvo da mordida na mesma rodada."}, {"habilidade": "Couro Camaleônico", "descricao_habilidade": "O varano possui 90% de camuflagem natural, o que torna extremamente difícil avistá-lo em vegetação, sombras ou outros locais de má visibilidade."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Velocirraptor',
    'Animal',
    31,
    3,
    '',
    $ATTR${"CON": 31, "FOR": 21, "DEX": 6, "AGI": 14, "INT": 3, "WILL": 1, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras Dianteiras", "descricao_habilidade": "Ataque duplo de garras corpo a corpo. Realiza dois ataques por turno causando dano de 1d10+4 cada."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque corpo a corpo. Dano de 1d6+2."}, {"habilidade": "Bote e Presa", "descricao_habilidade": "O raptor salta sobre o alvo. Se obtiver sucesso ao agarrar com as presas e garras dianteiras, na rodada seguinte ele começará a desferir chutes automaticamente com as garras traseiras em forma de foice. Isso gera dois ataques por rodada com dano igual a Força+1d6 (sem necessidade de testes para acertar). Desalojar o raptor preso exige sucesso em um Teste de Força da vítima."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Velocis',
    'Humanoide',
    15,
    1,
    '',
    $ATTR${"CON": 10, "FOR": 10, "DEX": 10, "AGI": 17, "INT": 7, "WILL": 7, "PER": 12, "CAR": 7}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Chifres", "descricao_habilidade": "Ataque físico corpo a corpo utilizando sua galhada. Dano de 1d10."}, {"habilidade": "Camuflagem", "descricao_habilidade": "Possui 90% de camuflagem em seu ambiente natural devido ao tom de sua pele."}, {"habilidade": "Conjuração de Magia", "descricao_habilidade": "Membros mais inteligentes conseguem conjurar feitiços, focando essencialmente em magias de proteção e detecção de ameaças."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Verme-das-Cavernas',
    'Monstro',
    1,
    0,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 0, "AGI": 5, "INT": 0, "WILL": 0, "PER": 5, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corpo a corpo simples. Causa 1 ponto de dano."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Massa de Vermes-das-Cavernas',
    'Monstro',
    62,
    0,
    '',
    $ATTR${"CON": 27, "FOR": 10, "DEX": 0, "AGI": 5, "INT": 0, "WILL": 0, "PER": 5, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Devorar", "descricao_habilidade": "Qualquer criatura no caminho do bando sofre 1d6 pontos de dano por rodada automaticamente. Este dano afeta mortos-vivos (mas não construtos) e não pode ser reduzido ou absorvido por testes de Armadura normais, exceto se a vítima estiver protegida por magias defensivas."}, {"habilidade": "Engolfar", "descricao_habilidade": "A massa de vermes pode engolfar criaturas que estejam a até 124 metros de distância entre si (calculado como 2 metros por PV atual do bando). Vítimas engolfadas não conseguem respirar, suportando um número de turnos igual aos seus pontos de Resistência antes de começarem a perder 1 PV extra por turno devido a asfixia."}, {"habilidade": "Mobilidade em Arena", "descricao_habilidade": "Quando estão se deslocando dentro de túneis e cavernas (sua arena natural), os vermes movem-se de forma muito ágil. Em campo aberto e ao ar livre, sua mobilidade é drasticamente reduzida."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Verme-Fantasma',
    'Espírito',
    10,
    0,
    '',
    $ATTR${"CON": 11, "FOR": 11, "DEX": 0, "AGI": 5, "INT": 0, "WILL": 0, "PER": 5, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque Surpresa", "descricao_habilidade": "Quando emerge de um cadáver para atacar, o verme-fantasma recebe um bônus de +3 em seu teste de Iniciativa na primeira rodada."}, {"habilidade": "Mordida do Limbo", "descricao_habilidade": "Ataque físico corpo a corpo. Se causar dano, a vítima deve passar em um Teste de Resistência com penalidade de -2. Em caso de falha, o alvo é transformado em um fantasma transparente e sem substância por algumas horas (com chances de se tornar permanente). Nesse estado, a vítima não pode interagir fisicamente, atacar, causar dano, ou portar equipamentos (suas roupas e armaduras caem no chão)."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Vespas da Ruptura',
    'Monstro',
    2,
    20,
    '',
    $ATTR${"CON": 1, "FOR": 1, "DEX": 0, "AGI": 10, "INT": 0, "WILL": 0, "PER": 15, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Nuvem de Ferro", "descricao_habilidade": "O bando envolve completamente criaturas de tamanho humano. Causa 1d6 pontos de dano por turno de forma contínua. Vítimas não têm direito a testes de absorção de Armadura regular, exceto se estiverem protegidas por magias de barreira ativas (como Proteção Mágica)."}, {"habilidade": "Picada Coletiva", "descricao_habilidade": "Ataque físico corpo a corpo do enxame. Causa 1 ponto de dano físico somado a um veneno debilitante que inflige 1d6 de dano extra."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Wolverine',
    'Monstro',
    21,
    1,
    '',
    $ATTR${"CON": 18, "FOR": 14, "DEX": 5, "AGI": 14, "INT": 2, "WILL": 2, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo utilizando suas garras afiadas. Realiza dois ataques por turno causando 1d6+3 de dano cada."}, {"habilidade": "Fúria", "descricao_habilidade": "Quando entra em combate ou é provocado, a criatura é tomada por uma selvageria implacável que eleva sua agressividade no campo de batalha."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Wyvern',
    'Monstro',
    21,
    1,
    '20 M',
    $ATTR${"CON": 28, "FOR": 14, "DEX": 5, "AGI": 16, "INT": 2, "WILL": 2, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo utilizando as garras de suas patas. Realiza dois ataques por rodada causando 1d6+3 de dano cada."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corpo a corpo com suas mandíbulas. Causa 1d6 de dano."}, {"habilidade": "Ferrão Venenoso de Cauda", "descricao_habilidade": "Ataque físico de cauda extremamente flexível com alcance de até 6 metros em qualquer direção. Causa 1d3 de dano. A vítima atingida deve realizar um Teste de Resistência com bônus de +1; se falhar, seus Pontos de Vida são reduzidos imediatamente a 0, exigindo um teste de Morte instantâneo. O veneno causa 4d6 de dano caso as regras de morte direta não sejam aplicadas."}, {"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar livremente e realizar manobras aéreas rápidas nos céus."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Wyvern (Variedade Rara)',
    'Monstro',
    21,
    1,
    '20 M',
    $ATTR${"CON": 28, "FOR": 14, "DEX": 5, "AGI": 16, "INT": 2, "WILL": 2, "PER": 20, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico utilizando garras corporais. Realiza dois ataques por turno causando 1d6+3 de dano cada."}, {"habilidade": "Mordida", "descricao_habilidade": "Ataque físico corpo a corpo simples. Causa 1d6 de dano."}, {"habilidade": "Sopro do Dragão", "descricao_habilidade": "Ataque ativo de sopro de chamas (Dano: 6d6+6). Não requer teste de acerto para o primeiro alvo; uma esquiva bem-sucedida da vítima reduz o dano sofrido pela metade. Esse ataque afeta criaturas vulneráveis apenas à magia, ignora resistências ou proteções mágicas normais, e ignora habilidades de Reflexão ou Deflexão. Limitado a 1 uso a cada 1 hora de descanso."}, {"habilidade": "Voo", "descricao_habilidade": "Capacidade de voar livremente e realizar botes e passagens rasantes no combate."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Besouro-tatu da Ruptura',
    'Demônio',
    42,
    6,
    '',
    $ATTR${"CON": 30, "FOR": 27, "DEX": 4, "AGI": 10, "INT": 6, "WILL": 6, "PER": 17, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo utilizando suas garras escavadoras. Realiza dois ataques por rodada, causando 3d6+3 de dano cada."}, {"habilidade": "Bote Subterrâneo", "descricao_habilidade": "A criatura leva um turno inteiro para mergulhar e desaparecer sob a terra. Algum tempo depois, ela ressurge em um ataque surpresa com garras. O alvo do bote sofre uma penalidade de -2 em testes de Esquiva. Se for bem-sucedido, o besouro-tatu imobiliza a vítima."}, {"habilidade": "Tragar e Mastigar", "descricao_habilidade": "Contra uma vítima imobilizada pelo seu Bote Subterrâneo, a criatura desfere um ataque automático de mandíbulas que causa 1d6 de dano por turno. A vítima pode realizar um Teste de Força por rodada para tentar se libertar."}, {"habilidade": "Radar Subterrâneo", "descricao_habilidade": "Enquanto está escavando sob a terra, o demônio possui sentidos de radar especiais, visão de raio-X e a capacidade de ver o invisível, detectando qualquer movimento com precisão absoluta."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Zumbi',
    'Morto-Vivo',
    13,
    0,
    '',
    $ATTR${"CON": 13, "FOR": 13, "DEX": 4, "AGI": 10, "INT": 0, "WILL": 0, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo utilizando suas mãos decrépitas. Realiza dois ataques por turno, causando 1d6+1 de dano cada."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Grande Zumbi',
    'Morto-Vivo',
    17,
    2,
    '',
    $ATTR${"CON": 16, "FOR": 16, "DEX": 4, "AGI": 10, "INT": 0, "WILL": 0, "PER": 11, "CAR": 0}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Garras", "descricao_habilidade": "Ataque físico corpo a corpo. Realiza dois ataques por rodada, causando 1d6+3 de dano cada."}, {"habilidade": "Ataque com Arma", "descricao_habilidade": "Ataque físico utilizando armas portadas. Causa o dano padrão da arma equipada somado a um bônus de +2."}]$ABIL$::jsonb,
    TRUE
);
INSERT INTO bestiary_monsters (campaign_id, name, category, pv, ip, movement, attributes, abilities, is_official)
VALUES (
    NULL,
    'Trilobita - Enxame',
    'Animal',
    15,
    1,
    '4 M',
    $ATTR${"CON": 6, "FOR": 2, "DEX": 6, "AGI": 8, "INT": 1, "WILL": 4, "PER": 8, "CAR": 2}$ATTR$::jsonb,
    $ABIL$[{"habilidade": "Ataque em Enxame", "descricao_habilidade": "Algumas centenas de pequenos trilobitas atacam em conjunto, causando de 1 ponto a 1d6 de dano por turno aos nadadores na mesma área."}, {"habilidade": "Dispersão", "descricao_habilidade": "O enxame não é propriamente 'destruído', mas se dispersa totalmente ao sofrer 15 pontos de dano acumulados."}]$ABIL$::jsonb,
    TRUE
);
    END IF;
END $REPAIR$;

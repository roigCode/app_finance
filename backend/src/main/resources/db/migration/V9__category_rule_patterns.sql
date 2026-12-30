-- Las palabras de una regla pasan de un único texto "a|b|c" (limitado a 255 caracteres en
-- total) a una fila por palabra, sin límite en el número de palabras.
create table category_rule_patterns (
    rule_id  bigint       not null references category_rules (id) on delete cascade,
    position integer      not null,
    pattern  varchar(255) not null,
    primary key (rule_id, position)
);

-- Reparte los patrones existentes: recorta, descarta vacíos y repetidos (sin distinguir
-- mayúsculas ni acentos, como el dominio) y conserva el orden de la primera aparición.
with words as (
    select r.id as rule_id, w.ord, btrim(w.word, E' \t\r\n') as word
    from category_rules r
    cross join lateral unnest(string_to_array(r.pattern, '|')) with ordinality as w(word, ord)
), distinct_words as (
    select distinct on (rule_id, normalized) rule_id, ord, word
    from (
        select rule_id, ord, word,
               regexp_replace(normalize(lower(word), NFD), '[\u0300-\u036f]', '', 'g') as normalized
        from words
        where word <> ''
    ) n
    order by rule_id, normalized, ord
)
insert into category_rule_patterns (rule_id, position, pattern)
select rule_id, row_number() over (partition by rule_id order by ord) - 1, word
from distinct_words;

-- Una regla sin ninguna palabra (p. ej. "|") nunca coincidía con nada.
delete from category_rules r
where not exists (select 1 from category_rule_patterns p where p.rule_id = r.id);

alter table category_rules drop column pattern;

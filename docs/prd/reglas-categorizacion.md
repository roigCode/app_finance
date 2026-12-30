---
dominio: reglas-categorizacion
estado: implementado
tags: [prd, dominio/reglas-categorizacion]
---

# PRD — Reglas de categorización automática

| Campo | Valor |
|---|---|
| Estado | Implementado |
| Versión | 3.0 |
| Última actualización | 2026-12-30 |
| Dominio | Reglas de categorización (`category_rules`) |
| Responsable | Equipo Mis Finanzas |

> Mantenimiento obligatorio: este PRD debe actualizarse en el mismo cambio de código que modifique el comportamiento de las reglas (modelo, API, lógica de coincidencia o UI). Ver `docs/README.md`.

**Relacionado:** [[prd/importacion]] (las reglas se aplican durante la importación), [[prd/categorias]] (categoría destino de la regla)

---

## 1. Propósito

Una **regla de categorización** asigna automáticamente una categoría a los movimientos importados que no traen categoría explícita, según las palabras que aparezcan en la descripción. Evita tener que clasificar a mano cada importación.

## 2. Objetivos y no-objetivos

**Objetivos**
- Definir patrones de texto que asignen una categoría.
- Aplicar esos patrones automáticamente durante la importación.
- Al crear o editar una regla, recategorizar los movimientos que cayeron en la categoría de respaldo.

**No-objetivos (fuera de alcance de este PRD)**
- Proceso de importación en sí → PRD Importación de extractos.
- Definición de categorías → PRD Categorías.

## 3. Modelo de datos

Una regla es una categoría destino más una **lista de palabras** (patrones), una fila por palabra. El agregado de dominio `CategoryRule` (puro) se separa de la entidad de persistencia `CategoryRuleJpaEntity`, que mapea ambas tablas.

Tabla `category_rules` (migración `V2__category_rules.sql`; `V9` elimina su antigua columna `pattern`):

| Campo | Tipo | Restricciones | Notas |
|---|---|---|---|
| `id` | `bigint` (identity) | PK | Determina la antigüedad y, con ella, la prioridad (RN-2). |
| `category_id` | `bigint` → `categories` | `NOT NULL` | Categoría destino que asigna la regla. |

Tabla `category_rule_patterns` (migración `V9__category_rule_patterns.sql`):

| Campo | Tipo | Restricciones | Notas |
|---|---|---|---|
| `rule_id` | `bigint` → `category_rules` | PK (con `position`), `ON DELETE CASCADE` | |
| `position` | `integer` | PK (con `rule_id`) | Orden de la palabra dentro de la regla, desde 0. |
| `pattern` | `varchar(255)` | `NOT NULL` | Una palabra o frase. |

**No hay límite en el número de palabras** de una regla; el de 255 caracteres es por palabra. Pueden existir varias reglas para la misma categoría o con palabras solapadas.

La `V9` reparte los patrones antiguos (`a|b|c`) en filas, descarta vacíos y repetidos y borra las reglas que no tenían ninguna palabra (p. ej. `|`), que nunca coincidían con nada.

## 4. Requisitos funcionales

| ID | Requisito |
|---|---|
| RF-1 | Crear una regla con una o varias palabras y una categoría destino. |
| RF-2 | Editar las palabras o la categoría de una regla. |
| RF-3 | Eliminar una regla. |
| RF-4 | Listar todas las reglas. |
| RF-5 | Al crear o editar una regla, recategorizar automáticamente los movimientos de respaldo que coincidan, y reportar cuántos se movieron. |

## 5. Reglas de negocio

| ID | Regla |
|---|---|
| RN-1 | **Coincidencia**: la regla coincide si **alguna** de sus palabras está contenida en la descripción, como **subcadena sin distinguir mayúsculas ni acentos**. La lógica vive en el servicio de dominio `PatternMatcher` (contexto `categorization`), que normaliza con el VO `shared/domain/TextNormalizer`; el agregado `CategoryRule` la expone como `matches(descripcion)`. |
| RN-2 | Durante la importación, a un movimiento sin categoría se le asigna la categoría de la **primera regla** que coincida, por **antigüedad** (`id` ascendente; editar una regla no cambia su posición); si ninguna coincide, va a la categoría de respaldo "Otros gastos" / "Otros ingresos" según el tipo (ver PRD Importación). |
| RN-3 | Al **guardar** una regla (alta o edición), se reaplican sus patrones a los movimientos que están en la categoría de respaldo del tipo correspondiente, moviendo los que coincidan a la categoría de la regla (caso de uso `CategoryRuleService.create`/`update`, que orquesta los puertos `RuleCategoryCatalog` y `TransactionRecategorizer`). |
| RN-4 | La recategorización **solo** toca movimientos de respaldo ("Otros gastos/ingresos"); nunca sobrescribe una categoría asignada explícitamente o por otra regla. |
| RN-5 | Si la categoría destino es **de una cuenta** concreta, solo se recategorizan movimientos de **esa** cuenta; si es **global**, se recategorizan con independencia de la cuenta. |
| RN-6 | El tipo (ingreso/gasto) de los movimientos recategorizados lo determina la categoría de respaldo del mismo tipo que la categoría destino. |
| RN-7 | Una categoría con reglas asociadas **no se puede eliminar** (ver PRD Categorías, RN-16). |
| RN-8 | Una regla tiene **al menos una palabra**. Cada una se recorta (`trim`); las vacías y las repetidas (sin distinguir mayúsculas ni acentos) se ignoran, conservando la primera. |

## 6. API

Base: `/api/category-rules`.

| Método | Ruta | Descripción | Respuesta |
|---|---|---|---|
| `GET` | `/api/category-rules` | Lista todas las reglas. | `200` + array. |
| `POST` | `/api/category-rules` | Crea una regla y la reaplica al respaldo. | `201` + `RuleResponse`. |
| `PUT` | `/api/category-rules/{id}` | Actualiza una regla y la reaplica. | `200` / `404` si no existe. |
| `DELETE` | `/api/category-rules/{id}` | Elimina la regla. | `204`. |

**`RuleRequest`:** `{ "patterns": ["consum", "lidl", "spar"], "categoryId": 4 }`

**`RuleSaved`** (devuelto por alta/edición)**:** `{ "rule": { … }, "recategorized": 7 }` — `rule` es el read model `CategoryRuleView` (`patterns` + categoría destino anidada, reutilizando `CategoryView`) y `recategorized` es cuántos movimientos de respaldo se movieron a la categoría de la regla. El `GET` devuelve un array de `CategoryRuleView`.

## 7. UI/UX

La gestión de reglas vive en la **página de Categorías** (`pages/categories`), en la sección "Reglas de categorización automática".

- Tabla de reglas con sus palabras y su categoría (con su etiqueta de ámbito). Cada palabra se muestra en JetBrains Mono 12px sobre `--surface-2` con radio 6px; la categoría, como **chip** con punto de color y su mini-pill de ámbito (sistema de diseño).
- El formulario de alta/edición se abre en un **diálogo modal** (`<dialog>` nativo con `showModal()`), centrado en el viewport sin importar el scroll, con focus-trap, cierre con `Escape` (limpia el error) y devolución del foco al botón disparador. Campos: **Palabras** y **Categoría** (desplegable ordenado padre→subcategoría con ámbito).
- **Palabras** es un campo de etiquetas: `Enter` añade la palabra escrita como chip y su ✕ la quita. Se pueden añadir varias de golpe escribiéndolas o pegándolas separadas por `|` (al pegar, también por saltos de línea). Las vacías y repetidas se omiten. Al guardar se incluye la palabra escrita aunque no se haya pulsado `Enter`; sin ninguna palabra se avisa ("Añade al menos una palabra.") y no se envía.
- Si el backend rechaza la regla, el diálogo muestra su motivo (`detail`).
- La confirmación de borrado muestra la categoría y las tres primeras palabras ("… y N más").
- Tras guardar, se muestra un mensaje con el resultado: cuántos movimientos de "Otros gastos/ingresos" se recategorizaron, o que ninguno coincidió.
- Texto de ayuda que explica la coincidencia, el orden por antigüedad y cómo pegar varias palabras con `|`.

## 8. Validaciones y errores

| Caso | Comportamiento |
|---|---|
| Sin palabras (lista vacía o todas en blanco) | `400` (`@NotEmpty` + invariante "La regla necesita al menos una palabra"). |
| Palabra de más de 255 caracteres | `400` "Cada palabra de la regla puede tener como máximo 255 caracteres". |
| Categoría inexistente | `400` "Categoría no válida". |
| Editar regla inexistente | `404` "Regla no encontrada". |

## 9. Casos límite y notas

- La lógica de coincidencia es **compartida** entre la importación y la recategorización (`PatternMatcher`), de modo que ambas se comportan igual. `shared/domain/TextNormalizer` es la fuente única de la normalización.
- Con palabras solapadas entre reglas gana la más antigua. No hay prioridad explícita configurable.
- En la API el carácter `|` ya no separa alternativas: dentro de una palabra es un carácter más.

## 10. Backlog / mejoras futuras

- Prioridad/orden explícito de reglas.
- Reaplicar una regla a **todos** los movimientos (no solo a los de respaldo), bajo confirmación.
- Palabras con comodines o expresiones regulares.
- Reglas por cuenta (hoy el ámbito lo hereda la categoría destino, no la regla).

## 11. Decisiones pendientes / deuda técnica

| Tema | Situación actual | Decisión pendiente / deuda |
|---|---|---|
| Sin prioridad configurable | Con palabras solapadas gana la regla más antigua (orden determinista por `id`). | Valorar un campo de prioridad editable si la antigüedad no basta. |
| Recategorización limitada al respaldo | Guardar una regla solo recategoriza "Otros gastos/ingresos", no todos los movimientos. | Decisión consciente; valorar reaplicar a todo bajo confirmación (ver backlog). |

## 12. Referencias de código

Contexto `categorization` (arquitectura hexagonal + DDD, migrado en H6):

- Dominio: `categorization/domain/CategoryRule.java` (agregado, invariantes de las palabras y `matches`), `CategoryRuleId.java`, `PatternMatcher.java` (servicio de dominio de coincidencia) y los puertos de salida `CategoryRuleRepository`, `RuleCategoryCatalog`, `TransactionRecategorizer`.
- Aplicación: `categorization/application/CategoryRuleService.java` (implementa `FindRules`/`CreateRule`/`UpdateRule`/`DeleteRule`), read model `CategoryRuleView` + `CategoryRuleQueryPort`, resultado `RuleSaved`.
- Infraestructura: `categorization/infrastructure/persistence/` (`CategoryRuleJpaEntity`, `CategoryRuleJpaRepository`, `CategoryRuleJpaMapper`, `CategoryRulePersistenceAdapter`, `CategoryRuleQueryAdapter`, `RuleCategoryCatalogAdapter`, `TransactionRecategorizerAdapter` como ACL sobre el store de movimientos) y `categorization/infrastructure/web/` (`CategoryRuleController` + `CategoryRuleRequest`).
- Normalización compartida: `shared/domain/TextNormalizer.java` (fuente única; `service/ImportFileParser.normalizeHeader` delega aquí).
- La guarda de borrado de categorías con reglas se resuelve vía `categories/infrastructure/persistence/CategoryReferencesAdapter` apuntando a `CategoryRuleJpaRepository.existsByCategoryId`.
- Esquema: `db/migration/V2__category_rules.sql` y `V9__category_rule_patterns.sql`.
- Tests: dominio (`categorization/domain/CategoryRuleTest`, `PatternMatcherTest`), aplicación (`categorization/application/CategoryRuleServiceTest`, todas las ramas), adaptadores (`CategoryRulePersistenceAdapterTest` round-trip + read model + `existsByCategory` + orden por antigüedad, `CategoryRulePatternsMigrationTest` con los datos antiguos sobre la `V9`, `RuleCategoryCatalogAdapterTest`, `TransactionRecategorizerAdapterTest`) y contrato HTTP (`categorization/infrastructure/web/CategoryRuleControllerMvcTest`: validación de `CategoryRuleRequest`→400, forma JSON `{rule, recategorized}`, `DomainException`→`problem+json` con categoría no válida→400 y regla no encontrada→404). Normalización: `shared/domain/TextNormalizerTest`.
- Frontend: sección de reglas en `pages/categories/` (`categories.ts`, `categories.html`), modelos `CategoryRule` / `RuleRequest` / `RuleSaveResult` en `models.ts`. Tests: `categories.spec.ts` (Vitest) y `e2e/categories.spec.ts` (Playwright).
- Relacionado: PRD Importación de extractos, PRD Categorías, PRD Movimientos.

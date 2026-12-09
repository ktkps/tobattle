# ToBattle · руководство по созданию датапаков

Руководство рассчитано на ToBattle 0.1.0, Minecraft Java Edition 1.21.1, NeoForge 21.1.228 и Java 21. Готовый [пример](examples/first-datapack/) добавляет существо с Lua-эффектом, колоду, случайный бустер и упаковку с готовой колодой. Для колоды нужен активный стандартный датапак ToBattle.

## Быстрый старт и структура пакета

1. Скопируйте папку `examples/first-datapack` в `.minecraft/saves/<мир>/datapacks/`. На выделенном сервере используйте `<папка мира>/datapacks/`. Можно использовать ZIP с `pack.mcmeta` и `data/` прямо в корне архива.
2. Выполните `/datapack list`. Если набор доступен, но выключен, включите его через `/datapack enable` и выберите имя из автодополнения. Убедитесь, что стандартный набор ToBattle также включён.
3. Выполните `/reload`, затем `/tobattle validate` с правами оператора. В творческом режиме откройте вкладку бустеров ToBattle. Для просмотра определений откройте каталог через `/tobattle admincollection`.

Для нового набора скопируйте пример и замените `tobattle_example` своим пространством имён во всех путях, ссылках и ключах. Используйте строчные латинские буквы, цифры и подчёркивания. Работайте в UTF-8.

```text
first-datapack/
├── pack.mcmeta
├── LICENSE.txt
└── data/tobattle_example/tobattle/
    ├── cards/forest_guard.json
    ├── scripts/gain_armor.lua
    ├── lang/en_us.json
    ├── lang/ru_ru.json
    ├── decks/forest_patrol.json
    ├── boosters/
    │   ├── forest_pack.json
    │   └── forest_deck.json
    ├── edition.json          # необязательное оформление издания
    ├── visuals/              # необязательный общий глоссарий
    └── tests/                # необязательные сценарии
```

В `pack.mcmeta` задайте `"pack_format": 48` внутри объекта `pack`. ID ресурса берётся из имени папки пространства имён и пути файла: `cards/forest_guard.json` создаёт карту `tobattle_example:forest_guard`. Сохраняйте идентификаторы уже выпущенных карт, чтобы существующие экземпляры продолжали ссылаться на свои определения.

## Первая карта

Откройте [forest_guard.json](examples/first-datapack/data/tobattle_example/tobattle/cards/forest_guard.json). Формат карты использует `schema: 4` и `api: 4`. Поле `type` определяет тип карты: `creature`, `hero`, `spell`, `item` или `structure`. У дозорного `cost: 2`, `attack: 1`, `max_health: 3` и `durability: 0`. Для предмета задаётся прочность. Для других типов берите целое рабочее определение из [стандартного каталога](src/main/datapack/data/tobattle_catalog/tobattle/cards/) и меняйте поля по одному.

- `data["tobattle:appearance"]` задаёт визуальное оформление. В примере используются рамка `common` и модель `minecraft:wolf`.
- `data["tobattle:collection"].rarity` указывает коллекционную редкость. Для предсказуемого поведения используйте ту же редкость в `appearance.frame`. При проверке гарантий бустера учитывается рамка.
- `name` и `description` могут ссылаться на переводы через `@`. Например, `@tobattle_example.forest_guard.name` соответствует ключу `tobattle_example.forest_guard.name` в файле языка. Добавьте хотя бы английский текст в `lang/en_us.json` и при необходимости переводы в другие локали.
- У карты без собственного скрипта используйте `"programs": {}`. В примере `programs.play` указывает на [gain_armor.lua](examples/first-datapack/data/tobattle_example/tobattle/scripts/gain_armor.lua). Сервер вызывает этот скрипт при розыгрыше. Он читает величину из данных карты, прибавляет её к броне героя и завершает эффект через `api.finish()`.

Если меняете число брони, обновите текст в обеих локалях. Для примера описания с автоматически подставляемым числом посмотрите поле `tobattle:description_values` в [«Боевой стойке»](src/main/datapack/data/tobattle_catalog/tobattle/cards/absorb_draw.json). Дополнительные операции описаны в [справочнике по Lua](docs/lua-effect-tools.md).

## Колоды

В [forest_patrol.json](examples/first-datapack/data/tobattle_example/tobattle/decks/forest_patrol.json) используется `schema: 2`. Повторяйте ID в массиве `cards`, чтобы добавить несколько копий. Ссылки могут вести на карты других активных датапаков. Колода примера использует стандартного героя `tobattle_catalog:hero` и добавляет лесного дозорного.

Для обычной игровой колоды берите 20–100 коллекционных карт, включая ровно одного стартового героя. В колоде может быть до четырёх экземпляров обычной карты и до одного экземпляра каждой легендарной. Герой входит в общий размер и начинает бой на столе. Если авторская колода предназначена для автоматического подбора мобам, она может указать `value` от 1 до 100.

## Бустеры

У обоих вариантов `schema: 1`, локализованный объект `name`, поле `cost` и обёртка `style`. В `style.background` и `style.accent` указывайте цвета в формате `#RRGGBB`. Строка `style.pattern` задаёт узор. Для текста на обороте можно добавить локализованный объект `description` до 240 символов на язык.

| Вариант | Поле состава | Что выдаёт |
| --- | --- | --- |
| [Случайный бустер](examples/first-datapack/data/tobattle_example/tobattle/boosters/forest_pack.json) | `"cards": 3` | Три карты из пула коллекционных карт того же **датапака**. Повторения возможны. |
| [Готовая колода](examples/first-datapack/data/tobattle_example/tobattle/boosters/forest_deck.json) | `"deck": "tobattle_example:forest_patrol"` | Заданную колоду целиком, включая героя. |

В случайном бустере `guarantees` резервирует места под указанную редкость или выше. Порядок редкостей: `common`, `rare`, `mythic`, `legendary`. Сумма гарантий должна уместиться в число карт, и в пуле должна быть хотя бы одна подходящая карта для каждой гарантии. `holographic_chance` — вероятность от 0 до 1. В примере случайному бустеру доступен только лесной дозорный, поэтому он выдаёт три его экземпляра. Добавьте новые карты в тот же набор, чтобы расширить пул. Через `data["tobattle:booster_eligible"]: false` можно исключить отдельную карту из случайного бустера.

## Оформление карты, модели и позы

В `tobattle:appearance` выбирается модель из реестра Minecraft. Для карточки с предметом укажите `item`, например `minecraft:golden_apple`. Для портрета укажите `entity`, например `minecraft:skeleton`. При доступной модели сущности портрет имеет приоритет. Рамка `frame` принимает `common`, `rare`, `mythic` и `legendary`. Используйте одинаковую редкость в рамке и `tobattle:collection.rarity`: рамка участвует в гарантиях бустера.

Поместите этот объект внутрь `data` карты:

~~~json
{
  "tobattle:appearance": {
    "frame": "common",
    "entity": "minecraft:skeleton",
    "entity_visual": {
      "yaw": 225,
      "pose": "standing",
      "arm_pose": "bow_and_arrow",
      "equipment": {
        "mainhand": "minecraft:bow",
        "head": "minecraft:chainmail_helmet",
        "chest": "minecraft:chainmail_chestplate"
      }
    }
  },
  "tobattle:collection": { "rarity": "common" }
}
~~~

| Поле в `entity_visual` | Как использовать |
| --- | --- |
| `yaw` | Поворот модели в градусах от 0 до 360. По умолчанию 225. |
| `pose` | Имя ванильной позы сущности строчными буквами, например `standing`, `crouching`, `swimming` или `sleeping`. От конкретной модели зависит, как отобразится поза. |
| `arm_pose` | Поза рук гуманоидной модели. Примеры: `item`, `block`, `bow_and_arrow`, `crossbow_hold`, `throw_spear`, `toot_horn`. Подберите соответствующий предмет в `mainhand` или `offhand`. |
| `equipment` | Предметы по слотам `mainhand`, `offhand`, `head`, `chest`, `legs`, `feet`. Значения — полные реестровые ID предметов. |
| `profession` | ID профессии жителя, например `minecraft:librarian`. |
| `saddled` | `true` для седла у подходящей модели, например свиньи. |

Экипировка портрета влияет на его внешний вид. Для реальной брони существа или героя задайте `data["tobattle:initial_armor"]`, а для игровых эффектов используйте Lua. Готовые примеры: [лучник с рогом](src/main/datapack/data/tobattle_catalog/tobattle/cards/skeleton_archer.json), [модель в кольчуге](src/main/datapack/data/tobattle_catalog/tobattle/cards/pigstep_fan.json) и [свинья с седлом](src/main/datapack/data/tobattle_catalog/tobattle/cards/battle_pig.json).

### Собственные PNG и модели

У карточек ToBattle 0.1.0 нет отдельного поля для произвольной PNG-иконки или файла модели. Чтобы подменить модель предмета, указанного в `item`, подготовьте отдельный **ресурс-пак для клиента**. Например, `assets/minecraft/models/item/golden_apple.json` может ссылаться на `tobattle_example:item/forest_emblem`, а текстура лежит в `assets/tobattle_example/textures/item/forest_emblem.png`. Замена базовой модели золотого яблока видна везде, где клиент рисует это яблоко. Если нужна независимая модель с отдельным реестровым ID, используйте предмет или сущность из подключённого мода и укажите зависимость аддона.

Для плоской иконки поместите в `assets/minecraft/models/item/golden_apple.json`:

~~~json
{
  "parent": "minecraft:item/generated",
  "textures": { "layer0": "tobattle_example:item/forest_emblem" }
}
~~~

Для объёмной модели используйте модель Java Edition, например экспорт из Blockbench, с её `elements`, текстурами и настройками `display`. Включите ресурс-пак в клиенте или раздайте его как серверный ресурс-пак. У датапака и ресурс-пака отдельные корни с собственными `pack.mcmeta`.

Маскот бустера поддерживает прямую ссылку на PNG. Этот вариант описан ниже. В мультиплеере ресурсы должны быть доступны всем клиентам, которые будут их видеть.

## Поля карты и правила

| Поле | Назначение |
| --- | --- |
| `type`, `cost`, `attack`, `max_health`, `durability` | Тип и базовые числа. У героя и постройки атака равна 0. У существа, героя и постройки здоровье положительное. У предмета здоровье 0 и положительная прочность. У остальных типов прочность 0. |
| `departure` | `default`, `ash` или `void`. Для постройки допустимы `default` и `void`. |
| `tags` | Массив ID для классификации и отбора целей. `tobattle:starting` помечает стартового героя, `tobattle:vigor` даёт бодрость, `tobattle:ranged` классифицирует дальнюю атаку. |
| `data` | Параметры определения. Для своих ключей используйте собственное пространство имён: `tobattle_example:armor`. |
| `properties` | Схема изменяемых свойств экземпляра. Например, `"tobattle_example:charges": {"type": "integer", "default": 2}`. |
| `uncollectible` | `true` исключает определение из коллекций, колод и случайных бустеров. Подходит для служебных карт. |
| `concealed`, `cleanup`, `continuous_access` | Настройки сокрытия, автоматической очистки и доступа непрерывных эффектов. Для типовой карты используйте значения по умолчанию. Для сложных эффектов см. [схему определения](src/main/java/com/ktkps/tobattle/core/CardDefinition.java) и [примеры Lua](examples/lua-prototype/pack/). |

В данных карты можно отключить жертву через `tobattle:sacrifice_allowed`, исключить карту только из случайного бустера через `tobattle:booster_eligible`, или подсказать ИИ смысл выбора через `tobattle:ai_target` (`any`, `harm`, `heal`, `benefit`, `ally`, `enemy`). Подтип `tobattle:subtype` становится тегом и ключом локализации подписи типа. Пример: `tobattle_example:scout` требует перевод `tobattle_example.scout`.

## Lua API 4

Для работы аддона достаточно JSON и, при необходимости, Lua. Java-код и сборка Gradle авторам датапаков не нужны. Сервер читает скрипты из `scripts/`, проверяет ссылки и выполняет их через Lua API ToBattle. Используйте поддерживаемые операции API и ссылки, полученные из контекста. Поля описания, глоссарий и модель служат для отображения.

### Первый эффект

Связь в JSON: `"programs": {"play": "tobattle_example:gain_armor"}`. Файл `scripts/gain_armor.lua` из примера:

~~~lua
return {api_version = 4, run = function(c)
  return api.perform('change_card', {
    target = c.hero,
    property = 'armor',
    operation = 'add',
    value = c.data['tobattle_example:armor']
  }, function() return api.finish() end)
end}
~~~

`c.hero` и `c.source` — ссылки на героя и исходную карту, `c.target` — выбранная цель, `c.actor` — текущий участник эффекта, `c.objects` — объекты, доступные этому контексту, `c.data` — параметры. Для сравнения ссылок используйте `refs.same`. Продолжение `api.perform` получает результат операции. Проверяйте его перед следующим шагом, если действие зависит от успеха предыдущего.

### Операции для типовых эффектов

Передавайте имя операции и таблицу параметров в `api.perform`. Используйте `c.target` в эффектах с выбором цели, а `c.hero` для собственного героя.

| Действие | Операция | Пример параметров Lua |
| --- | --- | --- |
| Взять карту | `draw` | `{count = 1}` |
| Нанести урон | `damage` | `{targets = {{target = c.target, amount = 3}}}` |
| Исцелить героя | `heal` | `{target = c.hero, amount = 2}` |
| Усыпить цель | `sleep` | `{target = c.target}` |
| Прибавить броню | `change_card` | `{target = c.hero, property = 'armor', operation = 'add', value = 2}` |
| Призвать существо | `summon` | `{definition = 'tobattle_example:forest_guard'}` |

Один вызов `damage` может содержать несколько целей. Для последовательных действий запускайте следующую операцию из продолжения предыдущей и завершайте последнее продолжение через `api.finish()`. Рабочий пример последовательности — [броня и добор](src/main/datapack/data/tobattle_catalog/tobattle/scripts/absorption.lua).

### Точки входа и события

| Задача | Куда подключать |
| --- | --- |
| Эффект в момент действия | `programs`: `battle_start`, `enter_board`, `play`, `sacrifice`, `turn_start`, `turn_end`, `death`. Постройки не поддерживают `play`, `enter_board` и `death`. |
| Выбор цели и условие розыгрыша | `play_targets` возвращает список ссылок допустимых целей. `play_check` возвращает логическое условие. Пример: [селектор целей](src/main/datapack/data/tobattle_catalog/tobattle/scripts/targets.lua) и [карта лечения](src/main/datapack/data/tobattle_catalog/tobattle/cards/heal.json). |
| Стоимость атаки и непрерывный эффект | `attack_cost` и `continuous`. См. [контракт Lua API](src/main/java/com/ktkps/tobattle/scripting/LuaEffectRuntime.java) и [пример непрерывного эффекта башни](src/main/datapack/data/tobattle/tobattle/scripts/tower.lua). |
| Реакция на отдельное событие | `listeners`: ключ — [имя сигнала](src/main/java/com/ktkps/tobattle/core/BattleSignal.java), значение — ID программы или объект с `program`, `handler`, `condition`, `active`, `zones`, `once`, `last_known`, `priority`, `per_level`. По умолчанию используется обработчик `run` в зоне `play_area`. Пример: [секрет существа](src/main/datapack/data/tobattle_catalog/tobattle/cards/creature_secret.json). |

Для эффектов с несколькими шагами посмотрите [отложенный урон](src/main/datapack/data/tobattle_catalog/tobattle/scripts/delayed.lua) и [массовые эффекты](src/main/datapack/data/tobattle_catalog/tobattle/scripts/effects.lua). Примеры показывают запросы карт, действия и подписки. Точные параметры операций `damage`, `heal`, `draw`, `summon`, `modify_card`, `change_resource`, `query_cards`, `subscribe` и других находятся в [реализации Lua API](src/main/java/com/ktkps/tobattle/scripting/LuaEffectRuntime.java). Дополнительные примеры: [работа с жизненным циклом](docs/lua-effect-tools.md) и [набор Lua-примеров](examples/lua-prototype/pack/).

## Описание, ключевые слова и локализация

Тексты карт и подсказок указываются в полях `name`, `description` и `title`. Строка с `@` ссылается на перевод в `data/<namespace>/tobattle/lang/<locale>.json`. Ключ в JSON начинается с пространства имён файла и записывается без `@`. Добавляйте `en_us.json` как базовый язык, остальные локали рядом. Для имени и описания обёртки бустера используются словари локалей прямо в JSON бустера.

~~~json
{
  "tobattle_example.forest_guard.name": "Лесной дозорный",
  "tobattle_example.forest_guard.description": "При розыгрыше ваш герой получает {armor} ед. брони.",
  "tobattle_example.keyword.scout": "Дозор",
  "tobattle_example.keyword.scout.description": "Карта лесного дозора."
}
~~~

Чтобы заполнить `{armor}` из данных карты, добавьте внутрь `data`:

~~~json
{
  "tobattle_example:armor": 2,
  "tobattle:description_values": {
    "armor": { "kind": "number", "data": "tobattle_example:armor" }
  }
}
~~~

`kind` бывает `number`, `damage` или `heal`. `number` поддерживает также буквальное целое через `value` вместо `data`. Для `damage` и `heal` указывайте ключ данных эффекта. Пример: [описание боевой стойки](src/main/datapack/data/tobattle_catalog/tobattle/cards/absorb_draw.json).

Для подсветки слова в описании добавьте объект в `appearance.keywords` внутри `tobattle:appearance`. Перевод `title` должен совпадать с формой слова в описании. Чтобы добавить глоссарий для набора, положите массив таких объектов в `visuals/keywords.json`:

~~~json
[
  {
    "title": "@tobattle_example.keyword.scout",
    "description": "@tobattle_example.keyword.scout.description",
    "symbol": "✦",
    "tag": "tobattle_example:scout",
    "color": 14272098
  }
]
~~~

Метка с `symbol` отображается при наличии `tag`, либо по положительной характеристике в `field`: `armor`, `attack`, `health`, `durability` или `target_priority`. Без символа запись можно использовать для подсказки в тексте. Для собственного значка на каталожной карте можно использовать `preview: true` в её ключевом слове или `data["tobattle:preview_markers"]` со списком тегов общего глоссария. Глоссарии загружаются вместе, поэтому добавляйте только нужные определения. Сначала задайте правила эффекта, затем его подсказку.

## Дополнительное оформление бустеров

Обёртка берёт основные цвета из `style.background` и `style.accent`. В `style.layout` можно переопределить расположение элементов, указав все пять полей: `logo_angle`, `edition_angle`, `logo_y`, `edition_y`, `art_y`. Пример значений по умолчанию: `-2`, `1`, `81`, `119`, `250`. Описание на обороте и локализованное имя берутся из `description` и `name`.

Для одного общего маскота пакета добавьте `data/<namespace>/tobattle/edition.json`:

~~~json
{
  "schema": 1,
  "name": { "en_us": "Forest Edition", "ru_ru": "Лесное издание" },
  "mascot": { "type": "entity", "id": "minecraft:wolf", "pose": "portrait", "effect": "none" },
  "ornament": {
    "text": { "en_us": "FOREST", "ru_ru": "ЛЕС" },
    "angle": -12
  }
}
~~~

Маскот может использовать `entity`, `item` или `texture`. Для `texture` укажите полный путь ресурса, например `tobattle_example:textures/booster/wolf.png` из клиентского ресурс-пака. Доступные позы: `portrait`, `head`, `head_angry`, `floating_head`. Для `floating_head` нужны сущность корпуса и `secondary` с ID сущности головы. Ракурс головы выбирает `secondary_pose`, положение композиции — `composition`. Для PNG с позой `head` используется раскладка скина Minecraft. Эффекты маскота: `none`, `split_sepia_holo`, `split_holo`. [Поля и ограничения обёртки](src/main/java/com/ktkps/tobattle/booster/BoosterDefinition.java)

В `composition` можно задавать `head_x`, `head_y`, `head_z` для положения головы, `head_pitch`, `head_yaw`, `head_roll` для поворота, `view_yaw` и `view_pitch` для ракурса, `scale` и `body_center_y` для масштаба и центра корпуса. Для рук доступны `left_arm_pitch`, `right_arm_pitch`, `left_arm_roll`, `right_arm_roll`, для ног — `left_leg_pitch` и `right_leg_pitch`. Указывайте только те значения, которые нужно изменить.

Создание определения бустера делает его доступным во вкладке ToBattle. Чтобы назначить его обычным носителям или боссам, задайте ID в серверной настройке `worldBooster` или `bossBooster`. Подробности о [выдаче мировых бустеров](docs/world-booster-rewards.md).

## Команды и проверка

| Команда | Что проверяет или открывает |
| --- | --- |
| `/datapack list` и `/reload` | Активен ли пакет, загружаются ли текущие файлы. |
| `/tobattle validate` | Связи между определениями карт, Lua, переводами, колодами, бустерами и сценариями. |
| `/tobattle admincollection [mob]` | Каталог, просмотр карты и колоды мобов. Пример: `/tobattle admincollection minecraft:zombie`. |
| `/tobattle grantcard <player> <card> [count] [finish]` | Выдаёт тестовые копии. Например, `/tobattle grantcard @s tobattle_example:forest_guard 1`. Допустимые отделки предлагает автодополнение. |
| `/tobattle test bots <games> [seed]` | Прогон партий с колодами активных датапаков, например `/tobattle test bots 10 42`. |
| `/tobattle test scenarios` | Запускает сценарии из `tests/*.json`. |
| `/tobattle test status` и `/tobattle test stop` | Показывают состояние и останавливают запущенную проверку. |

Для команд ToBattle нужны права оператора второго уровня. Для проверки добавьте `tests/forest_setup.json`:

~~~json
{
  "schema": 1,
  "seed": 42,
  "first": "tobattle_example:forest_patrol",
  "second": "tobattle_catalog:starter",
  "steps": [
    { "action": "assert", "actor": 0, "card": "tobattle_catalog:hero", "zone": "play_area", "count": 1 }
  ]
}
~~~

После сохранения и перезагрузки сценарий проверит размещение стартового героя. `actor` — 0 или 1. Доступны `play`, `sacrifice`, `choose`, `end_turn`, `assert`. Для розыгрыша или жертвы нужен `card` в руке. Для выбора укажите индексы в `selected`. Для проверки используйте `health` героя или `count` для конкретных `card` и `zone`. Отчёты хранятся в `logs/tobattle-tests/`. [Справочник по прогону проверок](testing/README.md)

Перед распространением откройте обе упаковки в тестовом мире, разыграйте каждую карту с Lua-эффектом, проверьте длинные переводы в просмотре карты и осмотрите портреты с экипировкой на клиенте. Затем упакуйте `pack.mcmeta` и `data/` в корень ZIP.

## Лицензия примеров

[Встроенный датапак ToBattle](src/main/datapack/LICENSE.txt) и [готовый пример](examples/first-datapack/LICENSE.txt) распространяются под MIT. Их можно копировать, менять и публиковать с сохранением уведомления об авторских правах и текста лицензии. Оригинальный Java-код и ресурсы мода остаются под All Rights Reserved.

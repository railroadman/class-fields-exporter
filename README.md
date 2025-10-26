# Class Fields Exporter

Готовый CLI-проект (Maven, Java 17), который проходит по папке исходников **Java** и формирует JSON со списком *пользовательских* классов и их полей.

## Как собрать
```bash
cd class-fields-exporter
./mvnw -v || mvn -v
mvn -q -e package
```
Готовый JAR появится тут: `target/class-fields-exporter-1.0.0-shaded.jar`

## Как запустить
Минимально (сканируем `src/main/java` и пишем JSON в STDOUT):
```bash
java -jar target/class-fields-exporter-1.0.0-shaded.jar --src /path/to/your/project/src/main/java
```

С фильтрацией по пакету и выводом в файл:
```bash
java -jar target/class-fields-exporter-1.0.0-shaded.jar \
  --src /path/to/your/project/src/main/java \
  --pkg com.yourcompany \
  --out /path/to/out/classes.json
```

## Опции
- `--src <dir>` — корень с `.java` файлами (по умолчанию `src/main/java`)
- `--pkg <prefix>` — ограничить классами чьи FQN начинаются с префикса (например, `com.nayax.`)
- `--out <file>` — путь к выходному JSON (по умолчанию STDOUT)
- `--exclude-dirs <d1,d2,...>` — через запятую: подпапки, которые пропускаем (по умолчанию: `target,build,generated,.git,.idea,out`)
- `--include-interfaces` — включать интерфейсы (по умолчанию **нет**)
- `--with-annotations` — включать список аннотаций у полей (по умолчанию **да**)
- `--with-modifiers` — включать модификаторы у полей (по умолчанию **да**)

Проект по умолчанию игнорирует классы, помеченные `@Generated` (любой пакет) и файлы в папках из `--exclude-dirs`.

## Формат JSON
```json
[
  {
    "qualifiedName": "com.example.Foo",
    "kind": "class",
    "fields": [
      {"name":"id","type":"Long","modifiers":["private"],"annotations":["NotNull"]}
    ]
  }
]
```

## Лицензия
MIT

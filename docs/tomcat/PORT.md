# Передача PORT в Apache Tomcat 9

WAR-приложение не открывает сетевой порт самостоятельно: HTTP-порт принадлежит контейнеру Tomcat. Чтобы выполнить требование о конфигурации порта через переменную окружения, Tomcat можно настроить так:

1. В `conf/server.xml` измените HTTP Connector на параметр системного свойства:

```xml
<Connector port="${http.port}"
           protocol="HTTP/1.1"
           connectionTimeout="20000"
           redirectPort="8443" />
```

2. Создайте `bin/setenv.sh` (Linux/macOS) с содержимым:

```sh
#!/bin/sh
: "${PORT:=8080}"
CATALINA_OPTS="${CATALINA_OPTS:-} -Dhttp.port=${PORT}"
export CATALINA_OPTS
```

Сделайте файл исполняемым (`chmod +x bin/setenv.sh`) и задайте `PORT` в окружении перед запуском Tomcat. Например: `PORT=8090 ./bin/catalina.sh run`.

Для Windows создайте `bin/setenv.bat`:

```bat
@if not defined PORT set PORT=8080
set "CATALINA_OPTS=%CATALINA_OPTS% -Dhttp.port=%PORT%"
```

Затем запускайте Tomcat из того же окружения, где задан `PORT`. Параметры приложения (JWT, SQLite, SMTP, CORS) остаются в `.env` и передаются WAR через `-DENV_FILE=/абсолютный/путь/к/.env` либо через переменные окружения.

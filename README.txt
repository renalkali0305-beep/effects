Сборка (соберутся оба плагина)
1) На компьютере: JDK 21 + Maven, в этой папке: mvn package
2) Или залить содержимое папки (вместе с .github) на GitHub: Actions -> build -> скачать plugins.
Файлы effects/target/EggEffects-1.0.jar и core/target/EggCore-1.0.jar положить в plugins/.
Ядро Paper 1.21.11.

/effects                     меню эффектов
/egg                         баланс
/egg pay <ник> <сумма>       перевод
/egg buy                     где купить
/egg give|set <ник> <сумма>  для операторов
/egg reload                  перечитать конфиг

Скорборд: plugins/EggCore/config.yml

Команды берутся из плагина TeamSystem: положи его jar в plugins/ вместе с этими двумя.

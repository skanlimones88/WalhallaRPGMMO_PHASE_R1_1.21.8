WALHALLA MARKET — GUI AAA SETUP

Qué cambia en esta iteración
- /market abre una interfaz gráfica.
- /market open abre directamente el explorador.
- /market sellgui abre la publicación visual.
- /market minegui abre la gestión de anuncios propios.
- Los comandos legacy siguen funcionando: /market sell, /market list, /market buy, /market cancel, /market mine.

Cómo activar el NPC subastador
1) Sustituye el jar compilado de WalhallaMarket por el nuevo.
2) Reinicia el servidor.
3) Crea un NPC con Citizens o con tu plugin de NPC preferido.
4) Haz que ese NPC ejecute el comando:
   /market
   o bien:
   /market open

Flujo de jugador
- Click en el NPC -> interfaz principal del mercado.
- Explorar -> ver ofertas activas con filtros y orden.
- Publicar -> vender el objeto de la mano principal con ajuste de precio.
- Mis anuncios -> revisar y retirar publicaciones propias.

Observación
- Esta GUI reutiliza la misma base de datos market.db y el mismo backend de WCOIN.
- No hace falta migrar anuncios existentes.

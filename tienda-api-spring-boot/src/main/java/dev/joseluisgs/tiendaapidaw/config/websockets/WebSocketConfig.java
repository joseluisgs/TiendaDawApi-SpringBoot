package dev.joseluisgs.tiendaapidaw.config.websockets;

import dev.joseluisgs.tiendaapidaw.config.version.ApiVersion;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Configuración de los WebSockets
 * https://www.baeldung.com/websockets-spring
 * Se define un WebSocketHandler para cada entidad o tipo de notificación o evento
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    // T43: la versión validada y normalizada sale del bean ApiVersion
    private final ApiVersion apiVersion;

    public WebSocketConfig(ApiVersion apiVersion) {
        this.apiVersion = apiVersion;
    }

    // Registra uno por cada tipo de notificación que quieras con su handler y su ruta (endpoint)
    // Cuidado con la ruta que no se repita
    // Para coinectar con el cliente, el cliente debe hacer una petición de conexión
    // ws://localhost:3000/ws/v1/productos
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(webSocketProductosHandler(), "/ws/" + apiVersion.getValue() + "/productos");
    }

    // Cada uno de los handlers como bean para que cada vez que nos atienda
    @Bean
    public WebSocketHandler webSocketProductosHandler() {
        return new WebSocketHandler("Productos");
    }

}
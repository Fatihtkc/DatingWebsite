package com.datingapp.backend.controller;

import com.datingapp.backend.dto.message.ChatErrorDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.websocket.WebSocketRateLimiter;

import java.security.Principal;

import com.datingapp.backend.websocket.ConversationBroadcaster;

/** Test access to WebSocketMessageController's package-private error mapping. */
public final class WebSocketMessageControllerAccess {

    private WebSocketMessageControllerAccess(){
    }

    public static ChatErrorDTO toError(RuntimeException cause, String clientMessageId){
        return WebSocketMessageController.toError(cause, clientMessageId);
    }

    public static WebSocketMessageController controller(ConversationBroadcaster broadcaster, MessageService messages, WebSocketRateLimiter limiter){
        return new WebSocketMessageController(broadcaster, messages, limiter);
    }

    /** Sends like the STOMP handler and returns what the error handler would answer (null when it succeeded). */
    public static ChatErrorDTO sendAndCatch(WebSocketMessageController controller, SendMessageDTO dto, Principal principal){
        try{
            controller.receiveMessage(dto, principal);
            return null;
        } catch (WebSocketMessageController.SendFailedException failure){
            return controller.handleSendFailure(failure);
        }
    }
}

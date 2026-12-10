package com.app_theo_doi_suc_khoe.monitor;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Hidden
@RestController
@RequestMapping("/api/internal/monitor/twilio")
@RequiredArgsConstructor
class TwilioVoiceController {
    private final MonitorVoice voice;

    @PostMapping(value="/{call}/digit", consumes=MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces=MediaType.APPLICATION_XML_VALUE)
    String digit(@PathVariable UUID call, @RequestHeader(value="X-Twilio-Signature", required=false) String signature,
                 @RequestBody MultiValueMap<String, String> form, HttpServletRequest request) {
        rejectQuery(request);
        voice.twilioCallback(call, TwilioVoice.Callback.DIGIT, signature, form);
        return "<Response><Hangup/></Response>";
    }

    @PostMapping(value="/{call}/status", consumes=MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@PathVariable UUID call, @RequestHeader(value="X-Twilio-Signature", required=false) String signature,
                @RequestBody MultiValueMap<String, String> form, HttpServletRequest request) {
        rejectQuery(request);
        voice.twilioCallback(call, TwilioVoice.Callback.STATUS, signature, form);
    }

    private static void rejectQuery(HttpServletRequest request) {
        if (request.getQueryString() != null) {
            throw new com.app_theo_doi_suc_khoe.common.ApiException(HttpStatus.BAD_REQUEST, "Unexpected callback query.");
        }
    }
}


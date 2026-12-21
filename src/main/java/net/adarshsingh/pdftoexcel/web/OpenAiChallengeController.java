package net.adarshsingh.pdftoexcel.web;

import net.adarshsingh.pdftoexcel.config.AppProperties;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Proves to OpenAI that you own this server.
 *
 * When you submit the app, OpenAI's dashboard gives you a token and checks that this address
 * returns exactly that token as plain text:
 *   https://your-server/.well-known/openai-apps-challenge
 *
 * Set the token in the APP_OPENAI_CHALLENGE_TOKEN environment variable (on Railway: the
 * service's Variables tab) and restart. Until it's set, the address answers "404 Not Found".
 */
@RestController
public class OpenAiChallengeController {

    private final AppProperties properties;

    public OpenAiChallengeController(AppProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/.well-known/openai-apps-challenge")
    public ResponseEntity<String> challenge() {
        String token = properties.openaiChallengeToken();
        if (token == null || token.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(token.trim());
    }
}

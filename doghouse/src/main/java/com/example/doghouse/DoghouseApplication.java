package com.example.doghouse;

import org.springaicommunity.mcp.security.client.sync.config.McpClientOAuth2Configurer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.annotation.Id;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

@SpringBootApplication
public class DoghouseApplication {

    static void main(String[] args) {
        SpringApplication.run(DoghouseApplication.class, args);
    }

    @Bean
    ToolCallingAdvisor toolCallingAdvisor() {
        return ToolCallingAdvisor.builder()
                .conversationHistoryEnabled(true)
                .build();
    }

    @Bean
    public ChatMemory chatMemory(DataSource dataSources) {
        var jdbc = JdbcChatMemoryRepository.builder()
                .dataSource(dataSources)
                .build();

        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(jdbc)
                .maxMessages(20)
                .build();
    }

    @Bean
    public MessageChatMemoryAdvisor messageChatMemoryAdvisor(ChatMemory chatMemory) {
        return MessageChatMemoryAdvisor.builder(chatMemory)
                .build();
    }

    @Bean
    QuestionAnswerAdvisor questionAnswerAdvisor(VectorStore vectorStore) {
        return QuestionAnswerAdvisor.builder(vectorStore)
                .build();
    }

    @Bean
    Customizer<HttpSecurity> httpSecurityCustomizer() {
        return http -> http.with(McpClientOAuth2Configurer.mcpClientOAuth2());
    }
}

record Dog(@Id int id, String name, String description) {
}

interface DogRepository extends ListCrudRepository<Dog, Integer> {
}

@RestController
@ResponseBody
class AssistantController {

    private final ChatClient ai;

    AssistantController(
            ToolCallbackProvider dogAdaptionSchedule,
            QuestionAnswerAdvisor questionAnswerAdvisor,
            DogRepository repository,
            VectorStore vectorStore,
            MessageChatMemoryAdvisor messageChatMemoryAdvisor,
            ChatClient.Builder ai) {
        var systemPrompt = """
                 You are an AI powered assistant to help people adopt a dog from the adoptions agency named Pooch Palace with locations in Antwerp, Seoul, Tokyo, Singapore, Paris, Mumbai, New Delhi, Barcelona, San Francisco, and London.
                 Information about the dogs availables will be presented below. If there is no information, then return a polite response suggesting wes don't have any dogs available.
                If somebody asks you about animals, and there's no information in the context, then feel free to source the answer from other places.
                If somebody asks for a time to pick up the dog, don't ask other questions: simply provide a time by consulting the tools you have available.
                """;

        Function<EmptyToolInput, String> dogsHandler = input -> readToolContent("tools/dogs.md");
        var dogsTool = FunctionToolCallback.builder("dogs", dogsHandler)
                .description("Provides information about dog breeds available in the Pooch Palace")
                .inputType(EmptyToolInput.class)
                .build();

        Function<EmptyToolInput, String> catsHandler = input -> readToolContent("tools/cats.md");
        var catsTool = FunctionToolCallback.builder("cats", catsHandler)
                .description("Provides information about cats available in the Pooch Palace")
                .inputType(EmptyToolInput.class)
                .build();

        repository.findAll().forEach(dog -> {
            var dogument = new Document("id: %s, name: %s, description: %s".formatted(
                    dog.id(), dog.name(), dog.description()
            ));
            vectorStore.add(List.of(dogument));
        });

        this.ai = ai
                .defaultSystem(systemPrompt)
                .defaultAdvisors(messageChatMemoryAdvisor, questionAnswerAdvisor)
                .defaultTools(dogsTool, catsTool, dogAdaptionSchedule)
                .build();
    }

    @GetMapping("/ask")
    String ask(@AuthenticationPrincipal OidcUser user) {
        String conversationId = user.getSubject();
        return this.ai.prompt()
                .user("when can i pick up Daisy from the Barcelona Pooch Palace location?")
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }

    private record EmptyToolInput() {
    }


    record DogAdaptionSuggestion(int id, String name) {
    }

    private static String readToolContent(String path) {
        try {
            var resource = new ClassPathResource(path);
            return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read tool content: " + path, ex);
        }
    }
}

//@Service
//class DogAdaptionSchedule {
//
//    @Tool(description = "schedule an appointment to pick up a dog or adapt a dog from a pooch palace location")
//    Instant schedule(@ToolParam int dogId) {
//        var i = Instant.now().plus(3, ChronoUnit.DAYS);
//        IO.println("Dog with id %s has been scheduled for adaption at %s".formatted(dogId, i));
//        return i;
//    }
//}

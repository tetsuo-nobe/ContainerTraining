package com.example.todo;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class TodoController {

    // 画面に表示するタイトル。環境変数 APP_TITLE で変更できる(application.properties 参照)
    private final String appTitle;

    private final TodoRepository repository;

    public TodoController(TodoRepository repository, @Value("${app.title}") String appTitle) {
        this.repository = repository;
        this.appTitle = appTitle;
    }

    /** アプリの情報を返す。以降のモジュールでは疎通確認やヘルスチェックにも使う。 */
    @GetMapping("/info")
    public Map<String, String> info() throws UnknownHostException {
        return Map.of(
                "title", appTitle,
                "hostname", InetAddress.getLocalHost().getHostName());
    }

    @GetMapping("/todos")
    public List<Todo> list() {
        return repository.findAll();
    }

    @PostMapping("/todos")
    public ResponseEntity<Todo> add(@RequestBody Map<String, String> body) {
        String title = body.get("title");
        if (title == null || title.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.add(title.trim()));
    }

    @PutMapping("/todos/{id}/toggle")
    public ResponseEntity<Todo> toggle(@PathVariable long id) {
        return repository.toggle(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/todos/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        return repository.delete(id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}

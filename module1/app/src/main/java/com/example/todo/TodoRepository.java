package com.example.todo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

/**
 * ToDo をローカルファイルに保存するリポジトリ。
 *
 * 【ハンズオンの題材】このクラスには、コンテナで動かすときに問題になる実装が含まれている。
 */
@Repository
public class TodoRepository {

    private static final Logger log = LoggerFactory.getLogger(TodoRepository.class);

    // 保存先がコードに固定されている(実行ディレクトリ配下の data/todos.json)
    private static final File DATA_FILE = new File("data/todos.json");

    private final ObjectMapper mapper = new ObjectMapper();

    public synchronized List<Todo> findAll() {
        return load();
    }

    public synchronized Todo add(String title) {
        List<Todo> todos = load();
        long nextId = todos.stream().mapToLong(Todo::id).max().orElse(0) + 1;
        Todo todo = new Todo(nextId, title, false);
        todos.add(todo);
        save(todos);
        log.info("ToDo を追加しました: id={}, title={}", nextId, title);
        return todo;
    }

    public synchronized Optional<Todo> toggle(long id) {
        List<Todo> todos = load();
        for (int i = 0; i < todos.size(); i++) {
            if (todos.get(i).id() == id) {
                Todo updated = todos.get(i).withDone(!todos.get(i).done());
                todos.set(i, updated);
                save(todos);
                return Optional.of(updated);
            }
        }
        return Optional.empty();
    }

    public synchronized boolean delete(long id) {
        List<Todo> todos = load();
        boolean removed = todos.removeIf(t -> t.id() == id);
        if (removed) {
            save(todos);
            log.info("ToDo を削除しました: id={}", id);
        }
        return removed;
    }

    private List<Todo> load() {
        if (!DATA_FILE.exists()) {
            return new ArrayList<>();
        }
        try {
            return mapper.readValue(DATA_FILE, new TypeReference<List<Todo>>() {});
        } catch (IOException e) {
            throw new IllegalStateException("データファイルの読み込みに失敗しました: " + DATA_FILE, e);
        }
    }

    private void save(List<Todo> todos) {
        try {
            DATA_FILE.getParentFile().mkdirs();
            mapper.writeValue(DATA_FILE, todos);
        } catch (IOException e) {
            throw new IllegalStateException("データファイルの書き込みに失敗しました: " + DATA_FILE, e);
        }
    }
}

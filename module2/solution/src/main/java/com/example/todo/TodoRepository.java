package com.example.todo;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

/**
 * ToDo をメモリ上に保持するリポジトリ。
 *
 * ローカルファイルへの保存をやめ、プロセスの状態を持ち運ぶ必要をなくした。
 * 本番で永続化が必要な場合は、データベースなどの外部サービス(バッキングサービス)に置き換える。
 */
@Repository
public class TodoRepository {

    private static final Logger log = LoggerFactory.getLogger(TodoRepository.class);

    // ToDo を ID をキーにしてメモリ上に保持する
    private final ConcurrentHashMap<Long, Todo> store = new ConcurrentHashMap<>();

    // ID の採番用カウンター
    private final AtomicLong sequence = new AtomicLong();

    public List<Todo> findAll() {
        // ID の順に並べて返す
        return store.values().stream()
                .sorted(Comparator.comparingLong(Todo::id))
                .toList();
    }

    public Todo add(String title) {
        long id = sequence.incrementAndGet();
        Todo todo = new Todo(id, title, false);
        store.put(id, todo);
        log.info("ToDo を追加しました: id={}, title={}", id, title);
        return todo;
    }

    public Optional<Todo> toggle(long id) {
        // ID が存在するときだけ、完了/未完了を反転した ToDo に置き換える
        return Optional.ofNullable(store.computeIfPresent(id, (key, t) -> t.withDone(!t.done())));
    }

    public boolean delete(long id) {
        boolean removed = store.remove(id) != null;
        if (removed) {
            log.info("ToDo を削除しました: id={}", id);
        }
        return removed;
    }
}

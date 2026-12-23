package com.example.todo;

/** ToDo 1件を表すデータ。 */
public record Todo(long id, String title, boolean done) {

    public Todo withDone(boolean newDone) {
        return new Todo(id, title, newDone);
    }
}

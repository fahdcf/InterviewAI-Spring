package com.interviewai.desktop.navigation;

import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.EventHandler;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

// Shares background task handling across the JavaFX screens.
public abstract class ScreenController {

    private boolean active = true;
    // The current task can be cancelled when its screen is disposed.
    private Task<?> pendingTask;

    protected final boolean isActive() {
        return active;
    }

    protected final void submit(Task<?> task, Executor executor) {
        EventHandler<WorkerStateEvent> success = task.getOnSucceeded();
        EventHandler<WorkerStateEvent> failure = task.getOnFailed();

        // Ignore task results after the user has left the screen.
        task.setOnSucceeded(
                event -> {
                    if (active && success != null) {
                        success.handle(event);
                    }
                });
        task.setOnFailed(
                event -> {
                    if (active && failure != null) {
                        failure.handle(event);
                    }
                });
        pendingTask = task;
        try {
            executor.execute(task);
        } catch (RejectedExecutionException busy) {
            task.cancel();
            if (active && failure != null) {
                failure.handle(new WorkerStateEvent(task, WorkerStateEvent.WORKER_STATE_FAILED));
            }
        }
    }

    // Mark the screen inactive before cancelling any pending work.
    public void dispose() {
        active = false;
        if (pendingTask != null) {
            pendingTask.cancel(true);
        }
    }
}

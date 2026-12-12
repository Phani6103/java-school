package edu.javaschool.visualization;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ExecutorServiceDemo {
    public static void main(String[] args) throws InterruptedException, ExecutionException {
        System.out.println("=== Try-with-resources ===");
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            compareSubmissionMethods(executor);
        }

        System.out.println("=== Traditional try-finally ===");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            compareSubmissionMethods(executor);
        } finally {
            executor.shutdown();
        }
    }

    private static void compareSubmissionMethods(ExecutorService executor)
            throws InterruptedException, ExecutionException {
        System.out.println("--- ExecutorService.submit() ---");
        Future<String> submittedTask = executor.submit(() -> {
            System.out.println("submit task running on " + Thread.currentThread().getName());
            return "Result from submit";
        });
        System.out.println("submit() returns Future; get(): " + submittedTask.get());

        System.out.println("--- CompletableFuture.supplyAsync() ---");
        CompletableFuture<String> supplyAsyncTask = CompletableFuture.supplyAsync(() -> {
            System.out.println("supplyAsync task running on " + Thread.currentThread().getName());
            return "Result from supplyAsync";
        }, executor).thenApply(String::toUpperCase);
        System.out.println("supplyAsync() returns CompletableFuture; chained result: " + supplyAsyncTask.get());
    }
}

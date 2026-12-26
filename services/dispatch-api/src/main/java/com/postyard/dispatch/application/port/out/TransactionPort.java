package com.postyard.dispatch.application.port.out;

import java.util.function.Supplier;

public interface TransactionPort {

    <T> T executeInTransaction(Supplier<T> action);

    void executeInTransaction(Runnable action);
}

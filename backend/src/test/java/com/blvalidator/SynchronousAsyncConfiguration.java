package com.blvalidator;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;

/**
 * En los tests, los métodos @Async corren en el mismo hilo: así un test puede comprobar el envío apenas
 * termina la llamada, sin esperas ni resultados intermitentes. "taskExecutor" es el nombre que @Async busca.
 */
@Configuration
public class SynchronousAsyncConfiguration {
    @Bean
    TaskExecutor taskExecutor() {
        return new SyncTaskExecutor();
    }
}

package io.github.justedlev.spawnkeeper.server;

import oshi.SystemInfo;
import oshi.hardware.NetworkIF;
import oshi.software.os.OSProcess;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.LongStream;

/**
 * Reads the counters of a process and of the network adapters from the operating system.
 */
final class UsageReader {

    private static final boolean LINUX = System.getProperty("os.name").startsWith("Linux");

    private final SystemInfo system = new SystemInfo();
    private final int processors = system.getHardware().getProcessor().getLogicalProcessorCount();

    /**
     * Bytes by network adapter of the whole computer.
     */
    record Traffic(Map<String, Long> received, Map<String, Long> sent) {
    }

    int processors() {
        return processors;
    }

    UsageSample read(ProcessHandle process, Traffic traffic) {
        Map<Long, Long> cpu = new HashMap<>();
        long memory = 0;
        // Some "java" programs on Windows only start the real one, and scripts can start others.
        long[] ids = LongStream.concat(
                LongStream.of(process.pid()),
                process.descendants().mapToLong(ProcessHandle::pid)
        ).toArray();
        long nanos = System.nanoTime();
        for (long id : ids) {
            OSProcess details = system.getOperatingSystem().getProcess((int) id);
            if (details != null) {
                cpu.put(id, details.getKernelTime() + details.getUserTime());
                memory += details.getResidentMemory();
            }
        }
        return new UsageSample(
                nanos, cpu, memory > 0 ? OptionalLong.of(memory) : OptionalLong.empty(),
                traffic.received(), traffic.sent()
        );
    }

    Traffic readTraffic() {
        Map<String, Long> received = new HashMap<>();
        Map<String, Long> sent = new HashMap<>();
        for (NetworkIF adapter : system.getHardware().getNetworkIFs()) {
            if (isPhysical(adapter)) {
                received.put(adapter.getName(), adapter.getBytesRecv());
                sent.put(adapter.getName(), adapter.getBytesSent());
            }
        }
        return new Traffic(received, sent);
    }

    /**
     * Traffic of virtual adapters, such as bridges and filters, also passes a physical one and would count twice.
     */
    private static boolean isPhysical(NetworkIF adapter) {
        // On Linux, OSHI reports a connector for every adapter that is up.
        return LINUX ? Files.exists(Path.of("/sys/class/net", adapter.getName(), "device"))
                : adapter.isConnectorPresent();
    }
}

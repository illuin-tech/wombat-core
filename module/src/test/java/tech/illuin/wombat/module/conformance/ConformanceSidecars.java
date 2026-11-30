package tech.illuin.wombat.module.conformance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.net.URI;
import java.time.Duration;

/**
 * The Boavizta and Ecologits sidecars, started once for every conformance test. Testcontainers removes them when the JVM
 * exits.
 */
public final class ConformanceSidecars
{
    /* The images the app ships (compose/, wombat-k8s), pinned by digest: boaviztapi 2.6.0 and ecologits-api 0.0.3 */
    private static final String BOAVIZTA_IMAGE = "ghcr.io/boavizta/boaviztapi@sha256:9e1fcaf1fa4b965c17fda75813e1471d40327a555c0bfe1a29735f37192b0250";
    private static final String ECOLOGITS_IMAGE = "ghcr.io/mlco2/ecologits-api@sha256:7293f5fa47c859e9349bd8b8665504556c788b8539a98d42e7c7ed82eb0f9c5e";
    private static final int BOAVIZTA_PORT = 5000;
    private static final int ECOLOGITS_PORT = 8000;
    private static final GenericContainer<?> boavizta = container(BOAVIZTA_IMAGE, BOAVIZTA_PORT, "/v1/utils/version");
    private static final GenericContainer<?> ecologits = container(ECOLOGITS_IMAGE, ECOLOGITS_PORT, "/v1beta/providers");

    private static final Logger logger = LoggerFactory.getLogger(ConformanceSidecars.class);

    static {
        boavizta.start();
        ecologits.start();
        logger.info("Conformance sidecars: boaviztapi {}, ecologits {}", boaviztaVersion(), ecologitsVersion());
    }

    private ConformanceSidecars() {}

    /** The base URI the app is configured with, e.g. {@code https://api.boavizta.org/v1/}. */
    public static URI boaviztaUri()
    {
        return uri(boavizta, BOAVIZTA_PORT, "/v1/");
    }

    public static URI ecologitsUri()
    {
        return uri(ecologits, ECOLOGITS_PORT, "/");
    }

    public static String boaviztaVersion()
    {
        return exec(boavizta, "pip show boaviztapi | sed -n 's/^Version: //p'");
    }

    /* The API image's own tag says nothing of the library it wraps, whose version sets the methodology */
    public static String ecologitsVersion()
    {
        return exec(ecologits, "ls -d /app/.venv/lib/python*/site-packages/ecologits-*.dist-info | sed 's/.*ecologits-//; s/.dist-info//'");
    }

    private static GenericContainer<?> container(String image, int port, String readinessPath)
    {
        return new GenericContainer<>(DockerImageName.parse(image))
            .withExposedPorts(port)
            .waitingFor(Wait.forHttp(readinessPath).forPort(port).withStartupTimeout(Duration.ofMinutes(2)))
        ;
    }

    private static URI uri(GenericContainer<?> container, int port, String path)
    {
        return URI.create("http://" + container.getHost() + ":" + container.getMappedPort(port) + path);
    }

    private static String exec(GenericContainer<?> container, String command)
    {
        try {
            Container.ExecResult result = container.execInContainer("sh", "-c", command);
            String version = result.getStdout().strip();
            return version.isEmpty() ? "unknown" : version;
        }
        catch (Exception e)
        {
            logger.warn("Could not read the version in {}", container.getDockerImageName(), e);
            return "unknown";
        }
    }
}

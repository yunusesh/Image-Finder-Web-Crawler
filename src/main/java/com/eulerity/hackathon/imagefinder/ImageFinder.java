package com.eulerity.hackathon.imagefinder;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

@WebServlet(
        name = "ImageFinder",
        urlPatterns = {"/main"}
)
public class ImageFinder extends HttpServlet {
    private static final long serialVersionUID = 1L;

    protected static final Gson GSON = new GsonBuilder().create();

    public static List<String> crawl(String url, int MAX_IMAGES, int MAX_PAGES) throws URISyntaxException {
        // Ensures threads are all using up to date information
        ConcurrentLinkedQueue<String> queue = new ConcurrentLinkedQueue<>();
        Set<String> visited = ConcurrentHashMap.newKeySet();
        List<String> image_links = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger imagesCount = new AtomicInteger(0);

        URI originalUri = new URI(url);
        String domain = originalUri.getHost();

        queue.add(url);
        visited.add(url);

        try (ExecutorService executor = Executors.newFixedThreadPool(5)) {

            Runnable crawlerTask = () -> {
                while (imagesCount.get() < MAX_IMAGES && visited.size() < MAX_PAGES) {
                    String cur = queue.poll();
                    try {
                        Document response = Jsoup.connect(cur).get();
                        Elements images = response.select("img");
                        Elements links = response.select("a[href]");

                        for (Element image : images) {
                            if (imagesCount.get() >= MAX_IMAGES) break;
                            String src = image.absUrl("src");
                            image_links.add(src);
                            imagesCount.incrementAndGet();
                        }

                        for (Element link : links) {
                            String href = link.attr("abs:href");
                            if (href.isEmpty()) continue;

                            try {
                                URI linkUri = new URI(href);
                                String linkHost = linkUri.getHost();
                                if (linkHost != null && linkHost.equalsIgnoreCase(domain) && visited.size() < MAX_PAGES) {
                                    if (!visited.contains(linkUri.toString())) {
                                        queue.offer(linkUri.toString());
                                        visited.add(linkUri.toString());
                                    }
                                }
                            } catch (URISyntaxException e) {
                                System.out.println("Invalid URL: " + href);
                            }
                        }

                    } catch (IllegalArgumentException | IOException e) {
                        System.out.println("Bad request: " + cur);
                    }
                }
            };

            // Run threads sequentially
            int numThreads = 5;
            for (int i = 0; i < numThreads; i++) {
                executor.submit(crawlerTask);
            }
            executor.shutdown();
            try {
                executor.awaitTermination(1, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }finally{
                System.out.println("Done, crawled " + image_links.size() + " images");
            }
        }

        return image_links;
    }


    @Override
    protected final void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        resp.setContentType("text/json");
        String path = req.getServletPath();
        String url = req.getParameter("url");

        int maxImages = 100;
        int maxPages = 100;

        try {
            if (req.getParameter("maxImages") != null) {
                maxImages = Integer.parseInt(req.getParameter("maxImages"));
                System.out.println(req.getParameter("maxImages"));
            }
            if (req.getParameter("maxPages") != null) {
                maxPages = Integer.parseInt(req.getParameter("maxPages"));
            }
        } catch (NumberFormatException e) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "maxImages and maxPages must be integers");
            return;
        }
        try {
            resp.getWriter().print(GSON.toJson(crawl(url, maxImages, maxPages)));
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }
}

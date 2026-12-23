import assert from "node:assert/strict";
import { test } from "node:test";
import { fill } from "../scripts/page.ts";

const template = "<head><!--head--></head><div id=\"root\"><!--page--></div>";

test("a page has its own title, description and address", () => {
	const html = fill(template, { path: "/events/cancel", title: "a \"b\" & <c>", description: "It's 1 < 2" }, "<p>$& $1</p>");
	assert.match(html, /<title>a &quot;b&quot; &amp; &lt;c><\/title>/);
	assert.match(html, /<meta name="description" content="It's 1 &lt; 2">/);
	assert.match(html, /<link rel="canonical" href="https:\/\/grass06\.github\.io\/script\.java\/events\/cancel">/);
	assert.ok(html.includes("<div id=\"root\" data-path=\"/events/cancel\"><p>$& $1</p></div>"), html);
	assert.ok(!html.includes("<!--"));
});

test("a page that isn't there has no address and isn't for search engines", () => {
	const html = fill(template, { path: "/404", title: "Not found", description: "" }, "");
	assert.ok(!html.includes("canonical"));
	assert.match(html, /<meta name="robots" content="noindex">/);
});

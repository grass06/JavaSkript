export interface Page {
	path: string;
	title: string;
	description: string;
}

const SITE = "https://grass06.github.io/script.java";

/** Puts a page into index.html. */
export function fill(template: string, { path, title, description }: Page, html: string): string {
	const head = [`<title>${escape(title)}</title>`];
	if (path === "/404") {
		head.push('<meta name="robots" content="noindex">');
	} else {
		head.push(
			`<meta name="description" content="${escape(description)}">`,
			`<link rel="canonical" href="${SITE}${path}">`,
			'<meta property="og:type" content="website">',
			'<meta property="og:site_name" content="script.java docs">',
			`<meta property="og:title" content="${escape(title.replace(" - script.java docs", ""))}">`,
			`<meta property="og:description" content="${escape(description)}">`,
			`<meta property="og:url" content="${SITE}${path}">`,
		);
	}
	return template.replace("<!--head-->", () => head.join("\n\t\t")).replace('<div id="root"><!--page-->', () => `<div id="root" data-path="${path}">${html}`);
}

function escape(text: string): string {
	return text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll('"', "&quot;");
}

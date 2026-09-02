const fs = require('fs');
const path = require('path');

const directoryPath = __dirname;
const toastCss = '<link rel="stylesheet" type="text/css" href="https://cdn.jsdelivr.net/npm/toastify-js/src/toastify.min.css">';
const toastJs = '<script type="text/javascript" src="https://cdn.jsdelivr.net/npm/toastify-js"></script>';
const toastFunc = `
    <script>
        function showToast(message, isSuccess = false) {
            if(typeof Toastify === 'undefined') {
                alert(message);
                return;
            }
            Toastify({
                text: message,
                duration: 3000,
                close: true,
                gravity: "top",
                position: "center",
                style: {
                    background: isSuccess ? "linear-gradient(to right, #10B981, #059669)" : "linear-gradient(to right, #EF4444, #DC2626)",
                    borderRadius: "8px",
                    fontWeight: "500",
                    boxShadow: "0 4px 6px -1px rgba(0, 0, 0, 0.1)"
                },
            }).showToast();
        }
    </script>
`;

fs.readdir(directoryPath, (err, files) => {
    if (err) {
        return console.log('Unable to scan directory: ' + err);
    } 

    files.forEach((file) => {
        if (path.extname(file) === '.html') {
            const filePath = path.join(directoryPath, file);
            let content = fs.readFileSync(filePath, 'utf8');

            let modified = false;

            // Inject CSS to <head>
            if (!content.includes('toastify-js/src/toastify.min.css') && content.includes('</head>')) {
                content = content.replace('</head>', `    ${toastCss}\n</head>`);
                modified = true;
            }

            // Inject JS and func before </body>
            if (!content.includes('function showToast') && content.includes('</body>')) {
                content = content.replace('</body>', `${toastJs}\n${toastFunc}\n</body>`);
                modified = true;
            }

            // Replace alert( with showToast( except for confirm( 
            if (content.includes('alert(')) {
                // We use regex to replace alert("msg") with showToast("msg").
                // Some alerts like alert(errorText) are also replaced.
                // We shouldn't replace alert in showToast definition itself.
                const safeContent = content.split('function showToast');
                let newMainContent = safeContent[0].replace(/\balert\s*\(/g, 'showToast(');
                
                content = newMainContent + 'function showToast' + safeContent[1];
                modified = true;
            }

            if (modified) {
                fs.writeFileSync(filePath, content, 'utf8');
                console.log(`Updated ${file}`);
            }
        }
    });
});

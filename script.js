function uploadImage() {
    const file = document.getElementById("imageInput").files[0];
    const resultDiv = document.getElementById("result");
    const loader = document.getElementById("loader");

    if (!file) {
        alert("Please select an image to upload.");
        return;
    }

    // UI Feedback
    resultDiv.classList.remove("visible");
    loader.style.display = "block";
    resultDiv.innerHTML = "";

    // Send the raw file directly as the body
    fetch("/upload", {
        method: "POST",
        headers: {
            'Content-Type': file.type
        },
        body: file
    })
    .then(response => {
        if (!response.ok) {
            return response.text().then(text => { throw new Error(text || response.statusText); });
        }
        return response.json();
    })
    .then(data => {
        loader.style.display = "none";
        
        const statusClass = data.status.toLowerCase().includes('real') ? 'status-real' : 
                           data.status.toLowerCase().includes('ai') ? 'status-ai' : 'status-uncertain';

        resultDiv.innerHTML = `
            <div class="result-card">
                <span class="status-badge ${statusClass}">${data.status}</span>
                <div class="score-display">
                    <span class="score-value">${data.score}%</span>
                    <span class="score-label">Authenticity Confidence</span>
                </div>
                <div class="metrics-grid">
                    <div class="metric-item">
                        <span class="metric-label">Noise</span>
                        <span class="metric-value">${data.noise}%</span>
                    </div>
                    <div class="metric-item">
                        <span class="metric-label">Edges</span>
                        <span class="metric-value">${data.edge}%</span>
                    </div>
                    <div class="metric-item">
                        <span class="metric-label">Colors</span>
                        <span class="metric-value">${data.colorVar}%</span>
                    </div>
                    <div class="metric-item">
                        <span class="metric-label">Texture</span>
                        <span class="metric-value">${data.texture}%</span>
                    </div>
                </div>
            </div>
        `;
        
        // Trigger entrance animation
        resultDiv.classList.add("visible");
    })
    .catch(error => {
        loader.style.display = "none";
        console.error("Error during upload:", error);
        resultDiv.innerHTML = `<p class="error-message">Error: ${error.message || "Server did not respond."}</p>`;
        resultDiv.classList.add("visible");
    });
}

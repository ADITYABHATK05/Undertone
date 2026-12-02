Yes. And honestly, I think Undertone has the potential to become much more interesting if you move beyond traditional image steganography.



The problem with a conventional steganography application is that most of its functionality already exists:

\- Hide text inside an image.

\- Encrypt the text.

\- Extract the text.

\- Calculate PSNR and SSIM.

\- Compare original and modified images.

Simply combining these features doesn't necessarily make the project novel.



My suggestion is to transform Undertone from an image-hiding application into an intelligent, adaptive and tamper-aware secure communication system.



Here are some ideas that could give it a much stronger identity.

1\. AI-assisted adaptive steganography

One of my strongest recommendations

















alphaxiv.org





Instead of hiding data in pixels using a fixed pattern, the application first analyzes the image and determines which regions are suitable for embedding.



For example:

\- A photograph of trees has many textured regions.

\- A photograph of a blue sky has large smooth regions.

\- A photograph of a building contains edges and detailed structures.

Your application could use computer vision to identify regions where embedding modifications are less visually noticeable.



How it would work:

1\. User selects an image.

2\. Image analysis engine examines texture, edges and local complexity.

3\. The application generates an embedding suitability map.

4\. It identifies the most suitable regions.

5\. Encrypted data is distributed across those regions.

6\. The receiver uses the same deterministic process to extract it.

What makes it interesting?



You aren't just hiding information. You're developing a system that decides where information should be hidden based on the characteristics of the image.



You can compare this against traditional LSB and measure the improvement.



2\. Self-healing steganography

Unusual project direction

















howknowledgeworks.com





This is one of the more interesting directions.



Imagine someone sends your stego image through a messaging application. The image gets compressed, some embedded bits are changed, and the receiver can no longer recover the complete message.



What if Undertone could recover at least part of the message despite this damage?



You could implement:

\- Error-correcting codes.

\- Redundant payload distribution.

\- Reed-Solomon error correction.

\- Payload reconstruction.

\- Recovery statistics.

Example

Suppose your original message is:



Meet me at 5 PM



After embedding and transmission, some bits become corrupted.



A normal LSB decoder might fail.



Your system could use redundant encoded data to reconstruct the original ciphertext, provided the corruption is within the recovery capability of the error-correction scheme.



The receiver could see:

Recovery report

Payload received



100%







Corrupted data recovered



Yes



Authentication

Verified



Illustrative interface; recovery depends on the error-correction capacity and type of image transformation.

Research angle: Measure how much corruption your system can tolerate compared with conventional LSB steganography.



3\. Multi-image secret distribution

Very interesting novelty potential





















Instead of hiding the entire secret message inside one image, distribute it across multiple images.



For example, the user selects five photographs.



The application:

1\. Encrypts the original message.

2\. Splits the encrypted payload into multiple shares.

3\. Distributes those shares among different images.

4\. Allows the receiver to reconstruct the original payload using the required number of images.

You could use a threshold secret-sharing technique.



For example, a 3-of-5 arrangement means:

\- Five images are generated.

\- Any three valid shares can reconstruct the secret.

\- One or two images alone reveal no information about the original secret, assuming a properly implemented secret-sharing scheme.

This is particularly interesting because the communication system no longer depends on a single carrier image.



Possible research contribution: Evaluate the trade-off between image count, payload capacity, robustness and reconstruction reliability.



4\. Intelligent cover-image selection

















ardaapp.com





This feature is slightly different from adaptive embedding.



Instead of asking the user to choose any image, Undertone evaluates several images and recommends the best one.



For example, the user selects 10 photographs.



The app analyzes each one and produces:

Image	Capacity suitability	Visual quality potential

Image 1	High	High

Image 2	Low	High

Image 3	Medium	Medium

Image 4	High	Medium



It then recommends the most suitable image for the payload.



You could calculate a suitability score based on:

\- Texture complexity.

\- Edge density.

\- Image resolution.

\- Available embedding capacity.

\- Expected distortion.

\- Estimated detectability.

Novelty opportunity: Build a multi-objective cover selection engine that explains why an image was selected instead of simply choosing the image with the most texture.

5\. Steganalysis-aware embedding

Strong research direction

















nature.com





This takes the project beyond traditional image quality comparison.



Most basic applications ask:



"Does the stego image look similar to the original?"



But a visually identical image is not necessarily statistically undetectable.



Your application could include an analysis module that estimates whether an image has suspicious statistical characteristics.



For example:

1\. Generate a stego image.

2\. Analyze its pixel and color-channel statistics.

3\. Calculate an estimated detectability risk.

4\. Identify regions with unusually high modifications.

5\. Suggest a lower-payload or alternative embedding strategy.

You could even create a small machine-learning model that classifies sample images as cover or stego.



The important distinction is that this would be an experimental detector, not proof that an image is undetectable.



6\. Image-transformation attack simulator

















anonymous.4open.science





This is a feature I would definitely include.



Rather than only showing that your algorithm successfully hides and extracts messages, let users test how well it survives real-world image transformations.



The app could simulate:

Attack	What happens

JPEG compression	Image is compressed

Resizing	Resolution changes

Cropping	Part of the image is removed

Gaussian noise	Random noise is introduced

Blur	Image details are reduced

Color adjustment	Brightness and contrast change

Screenshot simulation	Image is rendered and captured



After each operation, the user tries to extract the hidden message.



The application displays:

\- Extraction success or failure.

\- Percentage of recovered data.

\- Integrity verification result.

\- Recovery time.

\- Image quality after transformation.

This gives Undertone an actual experimental testing environment.



7\. Context-aware embedding profiles

Imagine the user doesn't understand LSB, YCbCr, DCT or other technical algorithms.



Instead of making them select algorithms manually, provide different operating profiles.

Choose your communication profile

Maximum visual quality

Profile 1



Minimal image modifications, with a relatively small payload.



Prioritizes imperceptibility.



Balanced

Profile 2



Balances payload capacity, visual quality and extraction reliability.



A general-purpose configuration.



High recovery

Profile 3



Uses additional redundancy and error correction to tolerate some data corruption.



Uses more image capacity.





The application could select and configure the embedding strategy based on the chosen profile and image characteristics.



This makes the app much easier to use while introducing an interesting optimization problem.



8\. What is already researched, and where is the opportunity?

I checked some existing research to avoid suggesting that established techniques are completely new.



This is important if you eventually want to present Undertone as a research-oriented project.

Proposed feature	Existing research?

Adaptive image embedding	Yes

Multi-image steganography	Yes

Error-correction-based recovery	Yes

Deep-learning steganography	Yes

Steganalysis-based security evaluation	Yes

Content-aware cover selection	Yes



For example:

\- A 2024 survey in ACM Computing Surveys reviews adaptive, spatial-domain, transform-domain and deep-learning steganography approaches. 

&#x20; DOI+1

\- A 2025 paper proposes a multi-image steganography scheme called ISS. 

&#x20; Springer Link

\- A 2025 paper proposes an adaptive multiple-image hiding framework with cover-image privacy protection. 

&#x20; ScienceDirect

\- Research on error correction and robust image steganography has also explored recovery after lossy image processing. 

&#x20; arXiv

So I wouldn't claim that any one of these features is a completely new invention.



The opportunity is to combine them into a new, measurable system with a specific contribution.

9\. My recommendation: Build Undertone 2.0

Rather than implementing all eight ideas independently, I'd combine the strongest ones into a single system.

Proposed project direction

Undertone 2.0

An Intelligent, Adaptive and Resilient Image-Based Secure Communication System



Android application · Offline-first · Cryptography · Computer vision · Image processing



















dribbble.com





The six main innovations

1\. Intelligent image analysis

&#x20;  

&#x20;  Automatically evaluates image characteristics and generates embedding suitability maps.

2\. Adaptive embedding engine

&#x20;  

&#x20;  Selects suitable embedding locations and adjusts the payload distribution based on image characteristics.

3\. Self-recovering payload

&#x20;  

&#x20;  Uses error-correcting codes and redundancy to recover data after certain types of corruption.

4\. Multi-image communication

&#x20;  

&#x20;  Splits encrypted data into multiple shares and allows reconstruction using a configurable threshold.

5\. Steganalysis evaluation

&#x20;  

&#x20;  Tests generated images using statistical analysis and an experimental cover/stego classifier.

6\. Transformation attack laboratory

&#x20;  

&#x20;  Tests how the embedded information survives compression, resizing, cropping and other image transformations.



10\. What could your actual research contribution be?

This is the most important part.



I would propose developing a technique called:



Resource-Aware Adaptive Payload Optimization (RAAPO)



This would be your own proposed optimization framework, not an established algorithm or a claim that nobody has done similar work.



The idea:



When someone wants to hide a message, your application evaluates:

\- Image complexity.

\- Payload size.

\- Image quality.

\- Available processing resources.

\- Expected transmission conditions.

\- Error-correction overhead.

It then determines an appropriate embedding configuration.



For example:

Example: Automatic embedding decision



Illustrative scenario

Selected image

Suitable

























Parameter	Evaluation

Image complexity	High

Payload size	12 KB

Selected embedding	Adaptive

Error correction	Enabled

Encryption	AES-256-GCM

Output format	PNG



Configuration generated



You could formulate an optimization objective such as:

\\\[

\\min \\left(

\\alpha D+

\\beta R+

\\gamma T+

\\delta C

\\right)

\\]



Where:

\- \\(D\\) = image distortion.

\- \\(R\\) = estimated detectability risk.

\- \\(T\\) = expected transmission recovery failure.

\- \\(C\\) = computational cost.

\- \\(\\alpha,\\beta,\\gamma,\\delta\\) = configurable weighting factors.

The algorithm would seek an embedding configuration that balances these competing requirements.



This is a more interesting research problem than simply implementing LSB and AES.



You would need to validate whether your optimization actually improves performance against conventional baselines.

11\. How I would evaluate the novelty

You should compare your proposed system against at least three baselines:

Baseline	Comparison

Basic LSB	Standard message hiding

Randomized LSB	Key-controlled embedding locations

Adaptive LSB	Image-aware embedding

Proposed RAAPO	Multi-objective, resource-aware configuration



Evaluate them using:

1\. PSNR and SSIM for visual quality.

2\. Payload capacity.

3\. Extraction accuracy.

4\. Recovery rate after image transformations.

5\. Steganalysis detection accuracy.

6\. Execution time and memory consumption on Android.

This would let you demonstrate measurable improvements rather than simply listing additional features.

